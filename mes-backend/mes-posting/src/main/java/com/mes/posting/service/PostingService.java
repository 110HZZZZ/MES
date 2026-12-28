package com.mes.posting.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mes.common.api.ApiResponse;
import com.mes.common.api.ErrorCode;
import com.mes.common.enums.HoldSource;
import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import com.mes.common.enums.MachineStatus;
import com.mes.common.enums.QTimeTaskStatus;
import com.mes.common.exception.BizException;
import com.mes.fsm.core.LotStateMachine;
import com.mes.fsm.core.TransitionGuard;
import com.mes.fsm.core.TransitionResult;
import com.mes.fsm.entity.HoldRecord;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.entity.LotStateHistory;
import com.mes.fsm.mapper.HoldRecordMapper;
import com.mes.fsm.mapper.LotMapper;
import com.mes.fsm.mapper.LotStateHistoryMapper;
import com.mes.modeling.entity.Machine;
import com.mes.modeling.entity.Recipe;
import com.mes.modeling.entity.Route;
import com.mes.modeling.entity.RouteStep;
import com.mes.modeling.mapper.MachineMapper;
import com.mes.modeling.mapper.RecipeMapper;
import com.mes.modeling.mapper.RouteMapper;
import com.mes.modeling.mapper.RouteStepMapper;
import com.mes.posting.dto.HoldRequest;
import com.mes.posting.lock.LotLockExecutor;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.mapper.QTimeTaskMapper;
import com.mes.qtime.service.QTimeService;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRuleChain;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 过账引擎（FR-03，技术核心）。
 *
 * 关键时序（AGENTS.md 架构要点）：
 *   Redis 锁 → 开事务 → 状态机校验 → 防呆规则链 → 乐观锁更新
 *   → 容量原子更新 → 写历史 / Q-Time 任务 → 提交事务 → 发 Kafka → 释放锁
 *
 * 并发规则（决策 D1/D2）：
 *   1. 先拿 Redis 锁再开事务；事务提交后再释放锁，顺序不可颠倒
 *   2. 乐观锁（version CAS）是最终防线，锁过期穿透时保证不重复过账
 *   3. 锁获取失败快速返回 409 语义；历史表 (lot_id, request_id) 唯一键幂等防重
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostingService {

    private final LotLockExecutor lotLockExecutor;
    private final TransactionTemplate transactionTemplate;
    private final LotMapper lotMapper;
    private final LotStateHistoryMapper historyMapper;
    private final HoldRecordMapper holdRecordMapper;
    private final MachineMapper machineMapper;
    private final RouteMapper routeMapper;
    private final RouteStepMapper routeStepMapper;
    private final RecipeMapper recipeMapper;
    private final QTimeTaskMapper qTimeTaskMapper;
    private final EventOutboxMapper outboxMapper;
    private final LotStateMachine lotStateMachine;
    private final TrackInRuleChain trackInRuleChain;
    private final QTimeService qTimeService;

    /** Track-In 进站（T2）：WAITING → PROCESSING，容量占用 +1 */
    public ApiResponse<Void> trackIn(String lotId, Long machineId, String requestId, String operator) {
        return lotLockExecutor.executeWithLotLock(lotId, () -> transactionTemplate.execute(tx -> {
            doTrackIn(lotId, machineId, requestId, operator);
            return ApiResponse.ok();
        }));
    }

    /** Track-Out 出站（T3/T4）：末道 → DONE，非末道 → 下一工序 WAITING */
    public ApiResponse<Void> trackOut(String lotId, String requestId, String operator) {
        return lotLockExecutor.executeWithLotLock(lotId, () -> transactionTemplate.execute(tx -> {
            doTrackOut(lotId, requestId, operator);
            return ApiResponse.ok();
        }));
    }

    /** Hold 暂扣（T5/T6）：WAITING/PROCESSING → HELD，来源区分手动 / Q-Time 自动 */
    public ApiResponse<Void> hold(String lotId, HoldRequest request) {
        return lotLockExecutor.executeWithLotLock(lotId, () -> transactionTemplate.execute(tx -> {
            doHold(lotId, request);
            return ApiResponse.ok();
        }));
    }

    /** Release 放行（T7）：HELD → WAITING，闭合暂扣记录 */
    public ApiResponse<Void> releaseHold(String lotId, String requestId, String operator) {
        return lotLockExecutor.executeWithLotLock(lotId, () -> transactionTemplate.execute(tx -> {
            doReleaseHold(lotId, requestId, operator);
            return ApiResponse.ok();
        }));
    }

    // ------------------------------------------------------------------
    // 事务体（锁内执行）
    // ------------------------------------------------------------------

    private void doTrackIn(String lotId, Long machineId, String requestId, String operator) {
        Lot lot = requireLot(lotId);
        requireIdempotent(lotId, requestId);
        int stepCount = routeStepCount(lot);

        TransitionResult result = fire(lot, LotEvent.TRACK_IN, stepCount);

        TrackInContext context = buildTrackInContext(lot, machineId);
        trackInRuleChain.fire(context);

        // 容量条件原子更新：影响行数 = 0 即容量已满（NFR-03，数据库侧最终裁决）
        if (machineMapper.tryOccupyCapacity(machineId) == 0) {
            throw new BizException(ErrorCode.MACHINE_CAPACITY_FULL);
        }
        // 乐观锁 CAS：影响行数 = 0 即锁穿透下的并发冲突（D1-2）
        casTransition(lot, result.toStatus(), lot.getCurrentStepSeq(), machineId);

        insertHistory(lot, LotEvent.TRACK_IN, result.toStatus(), machineId, operator, requestId);
        // 离开等待：取消本段 Q-Time 任务（FR-04-5）
        qTimeService.cancelTask(lotId, lot.getCurrentStepSeq(), LocalDateTime.now());
        insertOutbox(lot, LotEvent.TRACK_IN, result.toStatus());
    }

    private void doTrackOut(String lotId, String requestId, String operator) {
        Lot lot = requireLot(lotId);
        requireIdempotent(lotId, requestId);
        int stepCount = routeStepCount(lot);
        Long machineId = lot.getCurrentMachineId();

        TransitionResult result = fire(lot, LotEvent.TRACK_OUT, stepCount);

        // 容量释放；机台行缺失属数据异常，记录日志不阻塞状态流转
        if (machineMapper.releaseCapacity(machineId) == 0) {
            log.warn("容量释放未命中: lot={}, machine={}", lotId, machineId);
        }
        boolean done = result.toStatus() == LotStatus.DONE;
        Integer newSeq = done ? lot.getCurrentStepSeq() : lot.getCurrentStepSeq() + 1;
        casTransition(lot, result.toStatus(), newSeq, done ? null : machineId);

        insertHistory(lot, LotEvent.TRACK_OUT, result.toStatus(), machineId, operator, requestId);
        // 非末道：按规则注册下一段 Q-Time 等待任务（FR-04-2）
        if (!done) {
            qTimeService.registerTask(lotId, lot.getRouteId(), lot.getRouteVersion(),
                    newSeq, LocalDateTime.now());
        }
        insertOutbox(lot, LotEvent.TRACK_OUT, result.toStatus());
    }

    private void doHold(String lotId, HoldRequest request) {
        Lot lot = requireLot(lotId);
        requireIdempotent(lotId, request.requestId());
        int stepCount = routeStepCount(lot);

        TransitionResult result = fire(lot, LotEvent.HOLD, stepCount);

        // PROCESSING 态 Hold 的容量补偿释放（T6）
        Long machineId = lot.getCurrentMachineId();
        if (machineId != null) {
            machineMapper.releaseCapacity(machineId);
        }
        casTransition(lot, LotStatus.HELD, lot.getCurrentStepSeq(), null);

        HoldRecord record = new HoldRecord();
        record.setLotId(lotId);
        record.setSource(HoldSource.valueOf(request.source()).name());
        record.setReasonCode(request.reasonCode());
        record.setReasonDetail(request.reasonDetail());
        record.setOperator(request.operator());
        record.setQtimeTaskId(request.qtimeTaskId());
        record.setOpenedAt(LocalDateTime.now());
        holdRecordMapper.insert(record);

        insertHistory(lot, LotEvent.HOLD, LotStatus.HELD, machineId, request.operator(), request.requestId());
        // 离开等待取消 Q-Time 任务（FR-04-5）。
        // 系统自动 Hold（qtimeTaskId 非空）跳过：该任务由 Q-Time 扫描器标记 EXPIRED，
        // 且扫描器可能以模拟时钟运行，此处 cancelTask 不应触碰到期任务
        if (request.qtimeTaskId() == null) {
            qTimeService.cancelTask(lotId, lot.getCurrentStepSeq(), LocalDateTime.now());
        }
        insertOutbox(lot, LotEvent.HOLD, LotStatus.HELD);
    }

    private void doReleaseHold(String lotId, String requestId, String operator) {
        Lot lot = requireLot(lotId);
        requireIdempotent(lotId, requestId);
        int stepCount = routeStepCount(lot);

        TransitionResult result = fire(lot, LotEvent.RELEASE_HOLD, stepCount);

        casTransition(lot, LotStatus.WAITING, lot.getCurrentStepSeq(), null);

        // 闭合未关闭的暂扣记录
        holdRecordMapper.update(null, new LambdaUpdateWrapper<HoldRecord>()
                .eq(HoldRecord::getLotId, lotId)
                .isNull(HoldRecord::getClosedAt)
                .set(HoldRecord::getClosedAt, LocalDateTime.now())
                .set(HoldRecord::getCloseOperator, operator));

        insertHistory(lot, LotEvent.RELEASE_HOLD, result.toStatus(), null, operator, requestId);
        // 放行后重新注册 Q-Time 任务（T7，剩余窗口）
        qTimeService.registerTask(lotId, lot.getRouteId(), lot.getRouteVersion(),
                lot.getCurrentStepSeq(), LocalDateTime.now());
        insertOutbox(lot, LotEvent.RELEASE_HOLD, result.toStatus());
    }

    // ------------------------------------------------------------------
    // 私有支撑
    // ------------------------------------------------------------------

    private TransitionResult fire(Lot lot, LotEvent event, int stepCount) {
        TransitionResult result = lotStateMachine.fire(lot.getLotId(), lot.getStatus(), event,
                new TransitionGuard.LotSnapshot(lot.getLotId(), lot.getStatus(),
                        lot.getCurrentStepSeq(), lot.getRouteVersion(), stepCount));
        if (!result.allowed()) {
            throw new BizException(ErrorCode.LOT_STATE_INVALID, result.message());
        }
        return result;
    }

    private void casTransition(Lot lot, LotStatus toStatus, Integer stepSeq, Long machineId) {
        if (lotMapper.casUpdateStatus(lot.getLotId(), toStatus.name(), stepSeq, machineId,
                lot.getVersion()) == 0) {
            throw new BizException(ErrorCode.LOT_VERSION_CONFLICT);
        }
    }

    private Lot requireLot(String lotId) {
        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        if (lot == null) {
            throw new BizException(ErrorCode.LOT_NOT_FOUND);
        }
        return lot;
    }

    /** 幂等预检 + 历史表唯一键兜底（NFR-06 / D1） */
    private void requireIdempotent(String lotId, String requestId) {
        Long count = historyMapper.selectCount(new LambdaQueryWrapper<LotStateHistory>()
                .eq(LotStateHistory::getLotId, lotId)
                .eq(LotStateHistory::getRequestId, requestId));
        if (count > 0) {
            throw new BizException(ErrorCode.IDEMPOTENT_REJECT);
        }
    }

    private int routeStepCount(Lot lot) {
        Route route = routeMapper.selectById(lot.getRouteId());
        if (route == null || !route.getVersion().equals(lot.getRouteVersion())) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND,
                    "路线版本不存在: route=" + lot.getRouteId() + " v" + lot.getRouteVersion());
        }
        Long count = routeStepMapper.selectCount(new LambdaQueryWrapper<RouteStep>()
                .eq(RouteStep::getRouteId, lot.getRouteId()));
        if (count == 0) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "路线无工序定义");
        }
        return count.intValue();
    }

    /** 组装防呆上下文（§4）：机台 / Recipe 绑定 / Q-Time 状态 */
    private TrackInContext buildTrackInContext(Lot lot, Long machineId) {
        Machine machine = machineMapper.selectById(machineId);
        if (machine == null) {
            throw new BizException(ErrorCode.MACHINE_NOT_FOUND);
        }
        String expectedRecipe = null;
        RouteStep step = routeStepMapper.selectOne(new LambdaQueryWrapper<RouteStep>()
                .eq(RouteStep::getRouteId, lot.getRouteId())
                .eq(RouteStep::getStepSeq, lot.getCurrentStepSeq()));
        if (step != null && step.getDefaultRecipeId() != null) {
            Recipe recipe = recipeMapper.selectById(step.getDefaultRecipeId());
            if (recipe != null) {
                expectedRecipe = recipe.getRecipeCode() + "#" + recipe.getVersion();
            }
        }
        // FR-05-4：硬超时（含自动 Hold 尚未执行到的临界窗口）拒绝进站，须先走超时处置流程
        boolean qtimeExpired = qTimeTaskMapper.selectCount(new LambdaQueryWrapper<QTimeTask>()
                .eq(QTimeTask::getLotId, lot.getLotId())
                .le(QTimeTask::getDueTimeoutAt, LocalDateTime.now())
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(),
                        QTimeTaskStatus.WARNING.name(),
                        QTimeTaskStatus.EXPIRED.name()))) > 0;

        return TrackInContext.builder()
                .lotId(lot.getLotId())
                .lotStatus(lot.getStatus())
                .currentStepSeq(lot.getCurrentStepSeq())
                .prevStepCompleted(true)
                .machineId(machineId)
                .machineStatus(MachineStatus.valueOf(machine.getStatus()))
                .machineMaxQty(machine.getMaxQty())
                .machineCurrentQty(machine.getCurrentQty())
                .expectedRecipe(expectedRecipe)
                .loadedRecipe(machine.getLoadedRecipeCode())
                .qtimeExpired(qtimeExpired)
                .build();
    }

    private void insertHistory(Lot lot, LotEvent event, LotStatus toStatus,
                               Long machineId, String operator, String requestId) {
        LotStateHistory history = new LotStateHistory();
        history.setLotId(lot.getLotId());
        history.setEvent(event.name());
        history.setFromStatus(lot.getStatus());
        history.setToStatus(toStatus.name());
        history.setMachineId(machineId);
        history.setOperator(operator == null ? "SYSTEM" : operator);
        history.setRequestId(requestId);
        history.setBeforeVersion(lot.getVersion());
        history.setAfterVersion(lot.getVersion() + 1);
        historyMapper.insert(history);
    }

    /** Outbox 模式（D4）：事务内落库，投递器事务提交后发 Kafka */
    private void insertOutbox(Lot lot, LotEvent event, LotStatus toStatus) {
        EventOutbox outbox = new EventOutbox();
        outbox.setEventType("LOT_STATUS_CHANGED");
        outbox.setAggregateId(lot.getLotId());
        outbox.setPayload("{\"lotId\":\"" + lot.getLotId()
                + "\",\"event\":\"" + event.name()
                + "\",\"fromStatus\":\"" + lot.getStatus()
                + "\",\"toStatus\":\"" + toStatus.name()
                + "\",\"qty\":" + lot.getQty() + "}");
        outbox.setStatus("PENDING");
        outbox.setRetryCount(0);
        outboxMapper.insert(outbox);
    }
}
