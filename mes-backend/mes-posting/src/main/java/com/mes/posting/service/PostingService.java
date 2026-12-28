package com.mes.posting.service;

import com.mes.common.api.ApiResponse;
import com.mes.common.api.ErrorCode;
import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import com.mes.fsm.core.LotStateMachine;
import com.mes.fsm.core.TransitionGuard;
import com.mes.fsm.core.TransitionResult;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.entity.LotStateHistory;
import com.mes.fsm.mapper.LotMapper;
import com.mes.fsm.mapper.LotStateHistoryMapper;
import com.mes.modeling.mapper.MachineMapper;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import com.mes.qtime.service.QTimeService;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRuleChain;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.TimeUnit;

/**
 * 过账引擎（FR-03，本项目技术核心）。
 *
 * 关键时序（AGENTS.md 架构要点）：
 *   Redis 锁 → 开事务 → 状态机校验 → 防呆规则链 → 乐观锁更新
 *   → 容量原子更新 → 写历史 / Q-Time 任务 → 提交事务 → 发 Kafka → 释放锁
 *
 * 并发规则（决策 D1）：
 *   1. 先拿 Redis 锁再开事务；事务提交后再释放锁，顺序不可颠倒
 *   2. 乐观锁（version CAS）是最终防线，锁穿透时保证不重复过账
 *   3. 锁获取失败快速返回 409 语义，不长时间自旋占用线程
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostingService {

    private static final long LOCK_WAIT_SECONDS = 3;
    private static final long LOCK_LEASE_SECONDS = 10;

    private final RedissonClient redissonClient;
    private final TransactionTemplate transactionTemplate;
    private final LotMapper lotMapper;
    private final MachineMapper machineMapper;
    private final LotStateHistoryMapper historyMapper;
    private final EventOutboxMapper outboxMapper;
    private final LotStateMachine lotStateMachine;
    private final TrackInRuleChain trackInRuleChain;
    private final QTimeService qTimeService;

    /**
     * Track-In 进站（T2）：同一 Lot 并发请求下零重复过账（NFR-01）。
     */
    public ApiResponse<Void> trackIn(String lotId, Long machineId, String requestId) {
        return executeWithLotLock(lotId, () -> transactionTemplate.execute(status ->
                doTrackIn(lotId, machineId, requestId)));
    }

    /**
     * Track-Out 出站（T3/T4）。
     */
    public ApiResponse<Void> trackOut(String lotId, String requestId) {
        return executeWithLotLock(lotId, () -> transactionTemplate.execute(status ->
                doTrackOut(lotId, requestId)));
    }

    /**
     * 锁模板：入口串行化。等待上限可配置，超时快速失败（D1-3）。
     */
    private ApiResponse<Void> executeWithLotLock(String lotId, TransactionAction action) {
        RLock lock = redissonClient.getLock("lock:lot:" + lotId);
        boolean acquired = false;
        try {
            acquired = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
            if (!acquired) {
                return ApiResponse.fail(ErrorCode.LOT_LOCK_CONFLICT);
            }
            return action.doInTransaction();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ApiResponse.fail(ErrorCode.SYSTEM_ERROR, "获取批次锁被中断");
        } finally {
            if (acquired && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * Track-In 事务体（锁内执行）。
     * TODO(迭代2): 逐步填充以下步骤的完整实现与集成测试。
     */
    private ApiResponse<Void> doTrackIn(String lotId, Long machineId, String requestId) {
        // 1. 读取 Lot（带 version），不存在则 LOT_NOT_FOUND
        Lot lot = lotMapper.selectById(loadLotPk(lotId));
        // 2. 状态机合法性校验：WAITING + TRACK_IN → PROCESSING
        TransitionResult result = lotStateMachine.fire(lotId, lot.getStatus(), LotEvent.TRACK_IN,
                new TransitionGuard.LotSnapshot(lot.getLotId(), lot.getStatus(),
                        lot.getCurrentStepSeq(), lot.getRouteVersion(), null));
        // 3. 组装防呆上下文并执行短路规则链（机台状态 / Recipe 一致性 / 容量 / Q-Time）
        TrackInContext context = buildTrackInContext(lot, machineId);
        trackInRuleChain.fire(context);
        // 4. 容量原子占用：影响行数 = 0 即容量已满（NFR-03）
        int occupied = machineMapper.tryOccupyCapacity(machineId);
        // 5. 乐观锁状态转移：影响行数 = 0 即并发冲突，返回可重试 409（D1-2）
        // int updated = lotMapper.casUpdateStatus(lotId, PROCESSING.name(), lot.getCurrentStepSeq(),
        //         machineId, lot.getVersion());
        // 6. 写状态历史（幂等键 lot_id + request_id）
        // 7. 取消本段 Q-Time 等待任务（FR-04-5）
        // 8. 写 event_outbox（LOT_STATUS_CHANGED），事务提交后由投递器发 Kafka（D4）
        saveHistory(lot, LotEvent.TRACK_IN, LotStatus.PROCESSING, machineId, requestId);
        return ApiResponse.ok();
    }

    /**
     * Track-Out 事务体（锁内执行）：末道出站置 DONE，否则回 WAITING（T3/T4 守卫分流）。
     * TODO(迭代2): 释放容量 + 注册下一段 Q-Time 任务 + 完工事件。
     */
    private ApiResponse<Void> doTrackOut(String lotId, String requestId) {
        Lot lot = lotMapper.selectById(loadLotPk(lotId));
        TransitionResult result = lotStateMachine.fire(lotId, lot.getStatus(), LotEvent.TRACK_OUT,
                new TransitionGuard.LotSnapshot(lot.getLotId(), lot.getStatus(),
                        lot.getCurrentStepSeq(), lot.getRouteVersion(), null));
        saveHistory(lot, LotEvent.TRACK_OUT, result.toStatus(), lot.getCurrentMachineId(), requestId);
        return ApiResponse.ok();
    }

    private TrackInContext buildTrackInContext(Lot lot, Long machineId) {
        // TODO(迭代2): 查询机台 / Recipe 绑定 / Q-Time 状态，组装上下文
        return TrackInContext.builder()
                .lotId(lot.getLotId())
                .lotStatus(lot.getStatus())
                .machineId(machineId)
                .build();
    }

    private void saveHistory(Lot lot, LotEvent event, LotStatus toStatus,
                             Long machineId, String requestId) {
        LotStateHistory history = new LotStateHistory();
        history.setLotId(lot.getLotId());
        history.setEvent(event.name());
        history.setFromStatus(lot.getStatus());
        history.setToStatus(toStatus.name());
        history.setMachineId(machineId);
        history.setOperator("SYSTEM");
        history.setRequestId(requestId);
        history.setBeforeVersion(lot.getVersion());
        history.setAfterVersion(lot.getVersion() + 1);
        historyMapper.insert(history);
    }

    private Long loadLotPk(String lotId) {
        // TODO(迭代2): 按 lot_id 查询主键；此处骨架以 selectOne 代替
        var wrapper = new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Lot>();
        wrapper.eq(Lot::getLotId, lotId);
        Lot lot = lotMapper.selectOne(wrapper);
        if (lot == null) {
            throw new com.mes.common.exception.BizException(ErrorCode.LOT_NOT_FOUND);
        }
        return lot.getId();
    }

    @FunctionalInterface
    private interface TransactionAction {
        ApiResponse<Void> doInTransaction();
    }
}
