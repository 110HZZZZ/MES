package com.mes.app.qtime;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mes.common.api.ErrorCode;
import com.mes.common.enums.QTimeTaskStatus;
import com.mes.common.exception.BizException;
import com.mes.fsm.entity.HoldRecord;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.mapper.HoldRecordMapper;
import com.mes.fsm.mapper.LotMapper;
import com.mes.modeling.entity.Machine;
import com.mes.modeling.entity.MachineGroup;
import com.mes.modeling.entity.MachineGroupItem;
import com.mes.modeling.entity.Product;
import com.mes.modeling.entity.Route;
import com.mes.modeling.entity.RouteStep;
import com.mes.modeling.mapper.MachineGroupItemMapper;
import com.mes.modeling.mapper.MachineGroupMapper;
import com.mes.modeling.mapper.MachineMapper;
import com.mes.modeling.mapper.ProductMapper;
import com.mes.modeling.mapper.RouteMapper;
import com.mes.modeling.mapper.RouteStepMapper;
import com.mes.posting.dto.LotCreateRequest;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import com.mes.posting.service.LotService;
import com.mes.posting.service.PostingService;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.mapper.QTimeRuleMapper;
import com.mes.qtime.mapper.QTimeTaskMapper;
import com.mes.qtime.service.QTimeRuleService;
import com.mes.qtime.service.QTimeService;
import com.mes.qtime.service.impl.QTimeServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 迭代 4 · Q-Time 引擎闭环集成测试（FR-04 / FR-05-4 / NFR-04）。
 *
 * 真实环境：MySQL 8 + Redis（本机原生）；Kafka 未启动验证 Outbox 降级。
 * 时钟模拟：scanDue/scanFallback 接受任意 now，秒级触发验证无需真实等待。
 */
@SpringBootTest(properties = "mes.qtime.scheduler.enabled=false")
class QTimeEngineIntegrationTest {

    @Autowired private ProductMapper productMapper;
    @Autowired private MachineMapper machineMapper;
    @Autowired private MachineGroupMapper machineGroupMapper;
    @Autowired private MachineGroupItemMapper machineGroupItemMapper;
    @Autowired private RouteMapper routeMapper;
    @Autowired private RouteStepMapper routeStepMapper;
    @Autowired private QTimeRuleMapper ruleMapper;
    @Autowired private QTimeTaskMapper taskMapper;
    @Autowired private LotMapper lotMapper;
    @Autowired private HoldRecordMapper holdRecordMapper;
    @Autowired private EventOutboxMapper outboxMapper;
    @Autowired private LotService lotService;
    @Autowired private PostingService postingService;
    @Autowired private QTimeService qTimeService;
    @Autowired private QTimeRuleService ruleService;
    @Autowired private RedissonClient redissonClient;

    private String sfx;
    private Long productId;
    private Long routeId;
    private Long machineId;

    @BeforeEach
    void setUp() {
        // 清空 ZSet，隔离用例间刻度
        redissonClient.getScoredSortedSet(QTimeServiceImpl.KEY_DELAY).delete();
        sfx = Long.toHexString(System.nanoTime());
    }

    @AfterEach
    void tearDown() {
        redissonClient.getScoredSortedSet(QTimeServiceImpl.KEY_DELAY).delete();
        // 取消本用例遗留的活跃任务，避免污染后续用例的兜底扫描
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .likeRight(QTimeTask::getLotId, "LOT" + sfx.toUpperCase())
                .in(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name(),
                        QTimeTaskStatus.WARNING.name())
                .set(QTimeTask::getStatus, QTimeTaskStatus.CANCELLED.name())
                .set(QTimeTask::getCancelledAt, LocalDateTime.now()));
    }

    // ------------------------------------------------------------------
    // 场景测试
    // ------------------------------------------------------------------

    /** FR-04-3：到达预警阈值 → REGISTERED→WARNING + QTIME_WARNING 事件入 outbox；批次不 Hold */
    @Test
    void warningTriggeredBeforeTimeout() {
        long taskId = trackOutToWaiting();

        qTimeService.dispatchPending(10);
        // 预警刻度 dueWarningAt = registered + 0min，已到期；超时刻度在 +1min，未到期
        qTimeService.scanDue(LocalDateTime.now());

        QTimeTask task = taskMapper.selectById(taskId);
        assertThat(task.getStatus()).isEqualTo(QTimeTaskStatus.WARNING.name());

        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotIdOf(taskId)));
        assertThat(lot.getStatus()).isEqualTo("WAITING");

        Long warnings = outboxMapper.selectCount(new LambdaQueryWrapper<EventOutbox>()
                .eq(EventOutbox::getEventType, "QTIME_WARNING")
                .eq(EventOutbox::getAggregateId, lotIdOf(taskId)));
        assertThat(warnings).isEqualTo(1);
    }

    /** FR-04-4：硬超时 → 自动 Hold（AUTO_QTIME + qtime_task_id 回填）→ 任务 EXPIRED → 放行重注册 */
    @Test
    void autoHoldOnHardTimeoutAndReleaseReRegisters() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        qTimeService.dispatchPending(10);
        int triggered = qTimeService.scanDue(LocalDateTime.now().plusMinutes(2));
        assertThat(triggered).isGreaterThanOrEqualTo(1);

        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        assertThat(lot.getStatus()).isEqualTo("HELD");

        HoldRecord record = holdRecordMapper.selectOne(new LambdaQueryWrapper<HoldRecord>()
                .eq(HoldRecord::getLotId, lotId));
        assertThat(record).isNotNull();
        assertThat(record.getSource()).isEqualTo("AUTO_QTIME");
        assertThat(record.getReasonCode()).isEqualTo("QTIME_TIMEOUT");
        assertThat(record.getQtimeTaskId()).isEqualTo(taskId);
        assertThat(record.getOperator()).isEqualTo("SYSTEM");

        QTimeTask task = taskMapper.selectById(taskId);
        assertThat(task.getStatus()).isEqualTo(QTimeTaskStatus.EXPIRED.name());
        assertThat(task.getTriggeredAt()).isNotNull();

        // T7：放行后重新注册 Q-Time 任务（新窗口）
        postingService.releaseHold(lotId, "REL-" + sfx, "engineer");
        Lot after = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        assertThat(after.getStatus()).isEqualTo("WAITING");

        Long active = taskMapper.selectCount(new LambdaQueryWrapper<QTimeTask>()
                .eq(QTimeTask::getLotId, lotId)
                .in(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name(),
                        QTimeTaskStatus.WARNING.name()));
        assertThat(active).isEqualTo(1);
    }

    /** FR-04-5：离开等待（Track-In）取消任务，不误 Hold */
    @Test
    void cancelOnTrackInThenNoAutoHold() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        // 抢在超时前进站：离开等待
        postingService.trackIn(lotId, machineId, "TIN2-" + sfx, "operator");
        qTimeService.scanFallback(LocalDateTime.now().plusMinutes(2));

        QTimeTask task = taskMapper.selectById(taskId);
        assertThat(task.getStatus()).isEqualTo(QTimeTaskStatus.CANCELLED.name());

        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        assertThat(lot.getStatus()).isEqualTo("PROCESSING");

        Long holds = holdRecordMapper.selectCount(new LambdaQueryWrapper<HoldRecord>()
                .eq(HoldRecord::getLotId, lotId));
        assertThat(holds).isZero();
    }

    /** FR-04-4 并发一致性：人工 Hold 与自动 Hold 竞争 → 不双 Hold */
    @Test
    void manualHoldWinsThenAutoHoldGivesUp() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        // 人工把任务置为已到期（模拟等待已久），人工 Hold 的 cancelTask 不会取消到期任务
        LocalDateTime past = LocalDateTime.now().minusMinutes(1);
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getId, taskId)
                .set(QTimeTask::getDueWarningAt, past)
                .set(QTimeTask::getDueTimeoutAt, past));

        // 人工先 Hold
        postingService.hold(lotId, new com.mes.posting.dto.HoldRequest(
                "MANUAL", "MANUAL_QUALITY", "人工质检暂扣", "H-" + sfx, "engineer", null));

        // 自动 Hold 随后到点：应放弃而非双 Hold
        qTimeService.dispatchPending(10);
        qTimeService.scanDue(LocalDateTime.now().plusMinutes(2));

        Long holds = holdRecordMapper.selectCount(new LambdaQueryWrapper<HoldRecord>()
                .eq(HoldRecord::getLotId, lotId));
        assertThat(holds).isEqualTo(1);
        HoldRecord record = holdRecordMapper.selectOne(new LambdaQueryWrapper<HoldRecord>()
                .eq(HoldRecord::getLotId, lotId));
        assertThat(record.getSource()).isEqualTo("MANUAL");

        QTimeTask task = taskMapper.selectById(taskId);
        assertThat(task.getStatus()).isEqualTo(QTimeTaskStatus.CANCELLED.name());
    }

    /** D3 故障注入：Redis ZSet 数据丢失 → scanFallback 依表兜底，不漏 Hold */
    @Test
    void redisLossThenFallbackScanStillHolds() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        qTimeService.dispatchPending(10);
        // 模拟 Redis 数据丢失
        redissonClient.getScoredSortedSet(QTimeServiceImpl.KEY_DELAY).delete();

        qTimeService.scanDue(LocalDateTime.now().plusMinutes(2)); // 主通道无感知
        qTimeService.scanFallback(LocalDateTime.now().plusMinutes(2)); // 兜底触发

        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        assertThat(lot.getStatus()).isEqualTo("HELD");

        QTimeTask task = taskMapper.selectById(taskId);
        assertThat(task.getStatus()).isEqualTo(QTimeTaskStatus.EXPIRED.name());
    }

    /** D3 故障恢复：rebuild 依 qtime_task 重建 ZSet 后主通道恢复触发 */
    @Test
    void rebuildRestoresDelayQueue() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        qTimeService.dispatchPending(10);
        redissonClient.getScoredSortedSet(QTimeServiceImpl.KEY_DELAY).delete();

        int rebuilt = qTimeService.rebuild();
        assertThat(rebuilt).isGreaterThanOrEqualTo(1);

        qTimeService.scanDue(LocalDateTime.now().plusMinutes(2));

        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        assertThat(lot.getStatus()).isEqualTo("HELD");
    }

    /** FR-05-4：硬超时（自动 Hold 未执行）拒绝进站，须先走超时处置流程 */
    @Test
    void trackInRejectedOnExpiredQTime() {
        long taskId = trackOutToWaiting();
        String lotId = lotIdOf(taskId);

        // 任务置为已到期但不触发扫描（模拟自动 Hold 尚未执行到的临界窗口）
        LocalDateTime past = LocalDateTime.now().minusMinutes(1);
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getId, taskId)
                .set(QTimeTask::getDueWarningAt, past)
                .set(QTimeTask::getDueTimeoutAt, past));

        assertThatThrownBy(() -> postingService.trackIn(lotId, machineId, "TINX-" + sfx, "operator"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.QTIME_EXPIRED);
    }

    /** FR-04-1 规则校验：timeout 必须 > warning；同区间重复配置拒绝 */
    @Test
    void ruleValidation() {
        seed();
        // seed 已插入同区间规则，先移除再验证 CRUD 语义
        ruleMapper.delete(new LambdaQueryWrapper<QTimeRule>()
                .eq(QTimeRule::getRouteId, routeId));

        QTimeRule bad = baseRule();
        bad.setWarningMinutes(5);
        bad.setTimeoutMinutes(5);
        assertThatThrownBy(() -> ruleService.create(bad))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.PARAM_INVALID);

        QTimeRule first = baseRule();
        ruleService.create(first);
        assertThatThrownBy(() -> ruleService.create(baseRule()))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.DUPLICATE_CODE);

        // 停用后 registerTask 不再命中
        ruleService.changeEnabled(first.getId(), false);
        assertThat(ruleMapper.selectById(first.getId()).getEnabled()).isFalse();
    }

    // ------------------------------------------------------------------
    // 测试脚手架
    // ------------------------------------------------------------------

    /** 建模数据 + Lot 创建→投料→进站→出站（工序1→工序2 等待），返回注册的 Q-Time 任务 ID */
    private long trackOutToWaiting() {
        seed();
        String lotId = "LOT" + sfx.toUpperCase();
        String lot = lotService.createLot(new LotCreateRequest(
                lotId, productId, routeId, 25, "tester"));
        lotService.release(lot, "REL1-" + sfx, "tester");
        postingService.trackIn(lot, machineId, "TIN1-" + sfx, "tester");
        postingService.trackOut(lot, "TOUT1-" + sfx, "tester");

        QTimeTask task = taskMapper.selectOne(new LambdaQueryWrapper<QTimeTask>()
                .eq(QTimeTask::getLotId, lot)
                .orderByDesc(QTimeTask::getId)
                .last("LIMIT 1"));
        assertThat(task).as("Track-Out 后应按规则注册 Q-Time 任务").isNotNull();
        return task.getId();
    }

    private String lotIdOf(long taskId) {
        return taskMapper.selectById(taskId).getLotId();
    }

    private void seed() {
        Product product = new Product();
        product.setProductCode("P-" + sfx);
        product.setProductName("测试产品-" + sfx);
        productMapper.insert(product);
        productId = product.getId();

        MachineGroup group = new MachineGroup();
        group.setGroupCode("G-" + sfx);
        group.setGroupName("测试机台组-" + sfx);
        machineGroupMapper.insert(group);

        Machine machine = new Machine();
        machine.setMachineCode("M-" + sfx);
        machine.setMachineName("测试机台-" + sfx);
        machine.setStatus("IDLE");
        machine.setMaxQty(25);
        machine.setCurrentQty(0);
        machine.setVersion(0);
        machineMapper.insert(machine);
        machineId = machine.getId();

        MachineGroupItem item = new MachineGroupItem();
        item.setGroupId(group.getId());
        item.setMachineId(machine.getId());
        machineGroupItemMapper.insert(item);

        Route route = new Route();
        route.setRouteCode("R-" + sfx);
        route.setRouteName("测试路线-" + sfx);
        route.setVersion(1);
        route.setProductId(productId);
        routeMapper.insert(route);
        routeId = route.getId();

        for (int seq = 1; seq <= 2; seq++) {
            RouteStep step = new RouteStep();
            step.setRouteId(routeId);
            step.setStepSeq(seq);
            step.setStepCode("S" + seq + "-" + sfx);
            step.setStepName("工序" + seq);
            step.setMachineGroupId(group.getId());
            routeStepMapper.insert(step);
        }

        ruleMapper.insert(baseRule());
    }

    private QTimeRule baseRule() {
        QTimeRule rule = new QTimeRule();
        rule.setRouteId(routeId);
        rule.setRouteVersion(1);
        rule.setFromStepSeq(1);
        rule.setToStepSeq(2);
        rule.setWarningMinutes(0);   // 预警立即到期，配合时钟模拟
        rule.setTimeoutMinutes(1);   // 硬超时 1 分钟
        rule.setEnabled(true);
        return rule;
    }
}
