package com.mes.qtime.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mes.common.enums.QTimeTaskStatus;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.mapper.QTimeRuleMapper;
import com.mes.qtime.mapper.QTimeTaskMapper;
import com.mes.qtime.port.AutoHoldResult;
import com.mes.qtime.port.QTimeAutoHoldExecutor;
import com.mes.qtime.port.QTimeWarningPublisher;
import com.mes.qtime.service.QTimeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RScoredSortedSet;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;

/**
 * Q-Time 监控引擎实现（FR-04 / 决策 D3）。
 *
 * <p>可靠性设计：</p>
 * <ul>
 *   <li>先落库：任务与状态转移同事务写 qtime_task，Redis 丢失可依本表重建（D3）</li>
 *   <li>双刻度投递：ZSet 成员 {taskId}:W（预警刻度）/ {taskId}:T（超时刻度）</li>
 *   <li>主通道 + 兜底：scanDue 走 ZSet（延迟 ≤1s），scanFallback 每 10s 查表补偿（不漏 Hold）</li>
 *   <li>触发幂等：预警 CAS（REGISTERED→WARNING）、Hold 先行 + CAS 标记 EXPIRED，
 *       扫描器重放/并发扫描均不双触发；Hold 走过账引擎锁 + 状态机，与人工操作结果一致（不双 Hold）</li>
 *   <li>失败重试：Hold 未成功时 ZSet 重新入队（score=now+1s），直至终态</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QTimeServiceImpl implements QTimeService {

    /** Redis ZSet 延迟队列：预警/超时双刻度 */
    public static final String KEY_DELAY = "mes:qtime:delay";

    /** ZSet 成员后缀：预警刻度 / 超时刻度 */
    private static final String MEMBER_WARNING_SUFFIX = ":W";
    private static final String MEMBER_TIMEOUT_SUFFIX = ":T";

    /** 单轮扫描最大处理量，防止积压任务阻塞调度线程 */
    private static final int SCAN_BATCH = 200;

    private static final ZoneId ZONE = ZoneId.systemDefault();

    private final QTimeTaskMapper taskMapper;
    private final QTimeRuleMapper ruleMapper;
    private final RedissonClient redissonClient;
    private final QTimeAutoHoldExecutor autoHoldExecutor;
    private final QTimeWarningPublisher warningPublisher;

    /**
     * 与状态转移同事务落库（D3）。调用方处于过账事务内，
     * PROPAGATION_REQUIRED 加入同一事务，保证"转移成功则任务必落库"。
     * 无匹配规则时静默跳过（该区间未配置 Q-Time）。
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void registerTask(String lotId, Long routeId, Integer routeVersion,
                             Integer waitingStepSeq, LocalDateTime now) {
        QTimeRule rule = ruleMapper.selectOne(new LambdaQueryWrapper<QTimeRule>()
                .eq(QTimeRule::getRouteId, routeId)
                .eq(QTimeRule::getRouteVersion, routeVersion)
                .eq(QTimeRule::getToStepSeq, waitingStepSeq)
                .eq(QTimeRule::getEnabled, true));
        if (rule == null) {
            return;
        }
        QTimeTask task = new QTimeTask();
        task.setLotId(lotId);
        task.setQtimeRuleId(rule.getId());
        task.setWaitingStepSeq(waitingStepSeq);
        task.setDueWarningAt(now.plusMinutes(rule.getWarningMinutes()));
        task.setDueTimeoutAt(now.plusMinutes(rule.getTimeoutMinutes()));
        task.setStatus(QTimeTaskStatus.REGISTERED.name());
        task.setRegisteredAt(now);
        taskMapper.insert(task);
    }

    /**
     * 离开等待时取消未到期任务（FR-04-5）。
     * 已到期（due_timeout_at <= now）的任务不取消：它即将被扫描器按硬超时处置，
     * 取消会造成"超时未处置"，与 FR-05-4 拒绝进站逻辑冲突。
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void cancelTask(String lotId, Integer waitingStepSeq, LocalDateTime now) {
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getLotId, lotId)
                .eq(QTimeTask::getWaitingStepSeq, waitingStepSeq)
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .gt(QTimeTask::getDueTimeoutAt, now)
                .set(QTimeTask::getStatus, QTimeTaskStatus.CANCELLED.name())
                .set(QTimeTask::getCancelledAt, now));
    }

    @Override
    public int dispatchPending(int batchSize) {
        List<QTimeTask> pending = taskMapper.selectList(new LambdaQueryWrapper<QTimeTask>()
                .eq(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name())
                .isNull(QTimeTask::getDispatchedAt)
                .orderByAsc(QTimeTask::getId)
                .last("LIMIT " + Math.max(1, batchSize)));
        int count = 0;
        for (QTimeTask task : pending) {
            addToDelayQueue(task);
            taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                    .eq(QTimeTask::getId, task.getId())
                    .eq(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name())
                    .set(QTimeTask::getDispatchedAt, LocalDateTime.now()));
            count++;
        }
        return count;
    }

    @Override
    public int scanDue(LocalDateTime now) {
        RScoredSortedSet<String> delaySet = redissonClient.getScoredSortedSet(KEY_DELAY);
        Collection<String> members = delaySet.valueRange(0, true,
                toMillis(now), true, 0, SCAN_BATCH);
        int count = 0;
        for (String member : members) {
            // remove 成功 = 抢到该刻度，避免多实例/主兜双处理
            if (!delaySet.remove(member)) {
                continue;
            }
            String[] parts = member.split(":");
            if (parts.length != 2) {
                continue;
            }
            long taskId = Long.parseLong(parts[0]);
            boolean timeoutTick = member.endsWith(MEMBER_TIMEOUT_SUFFIX);
            try {
                if (timeoutTick) {
                    processTimeout(taskId, now);
                } else {
                    processWarning(taskId, now);
                }
                count++;
            } catch (Exception e) {
                log.error("Q-Time 刻度处理异常: member={}", member, e);
            }
        }
        return count;
    }

    @Override
    public int scanFallback(LocalDateTime now) {
        int count = 0;
        // 预警兜底：到期且仍 REGISTERED（ZSet 丢失场景）
        List<QTimeTask> warningDue = taskMapper.selectList(new LambdaQueryWrapper<QTimeTask>()
                .eq(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name())
                .le(QTimeTask::getDueWarningAt, now)
                .last("LIMIT " + SCAN_BATCH));
        for (QTimeTask task : warningDue) {
            try {
                processWarning(task.getId(), now);
                count++;
            } catch (Exception e) {
                log.error("Q-Time 兜底预警处理异常: task={}", task.getId(), e);
            }
        }
        // 超时兜底：到期且仍 REGISTERED/WARNING
        List<QTimeTask> timeoutDue = taskMapper.selectList(new LambdaQueryWrapper<QTimeTask>()
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .le(QTimeTask::getDueTimeoutAt, now)
                .last("LIMIT " + SCAN_BATCH));
        for (QTimeTask task : timeoutDue) {
            try {
                processTimeout(task.getId(), now);
                count++;
            } catch (Exception e) {
                log.error("Q-Time 兜底超时处理异常: task={}", task.getId(), e);
            }
        }
        return count;
    }

    @Override
    public int rebuild() {
        List<QTimeTask> active = taskMapper.selectList(new LambdaQueryWrapper<QTimeTask>()
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name())));
        for (QTimeTask task : active) {
            addToDelayQueue(task);
        }
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .set(QTimeTask::getDispatchedAt, LocalDateTime.now()));
        log.info("Q-Time 延迟队列重建完成，活跃任务数: {}", active.size());
        return active.size();
    }

    // ------------------------------------------------------------------
    // 刻度处理
    // ------------------------------------------------------------------

    /** 预警刻度：CAS REGISTERED→WARNING，胜者发预警事件（FR-04-3） */
    private void processWarning(long taskId, LocalDateTime now) {
        QTimeTask task = taskMapper.selectById(taskId);
        if (task == null || !QTimeTaskStatus.REGISTERED.name().equals(task.getStatus())) {
            return;
        }
        QTimeRule rule = ruleMapper.selectById(task.getQtimeRuleId());
        if (rule == null || !Boolean.TRUE.equals(rule.getEnabled())) {
            // 规则被禁用/删除：取消任务，规则变更对存量 Lot 下一轮扫描生效（FR-04-1）
            cancel(taskId, now);
            return;
        }
        int updated = taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getId, taskId)
                .eq(QTimeTask::getStatus, QTimeTaskStatus.REGISTERED.name())
                .set(QTimeTask::getStatus, QTimeTaskStatus.WARNING.name())
                .set(QTimeTask::getTriggeredAt, now));
        if (updated > 0) {
            warningPublisher.publishWarning(task, rule);
            log.info("Q-Time 预警触发: lot={}, task={}, step={}",
                    task.getLotId(), task.getId(), task.getWaitingStepSeq());
        }
    }

    /**
     * 超时刻度（FR-04-4）：先 Hold（过账引擎内含锁 + 状态机，天然幂等），后 CAS 标记 EXPIRED。
     * 终态结果落库；LOCK_CONFLICT/ERROR 重新入队（score=now+1s）下轮重试。
     */
    private void processTimeout(long taskId, LocalDateTime now) {
        QTimeTask task = taskMapper.selectById(taskId);
        if (task == null || !isActive(task.getStatus())) {
            return;
        }
        QTimeRule rule = ruleMapper.selectById(task.getQtimeRuleId());
        if (rule == null || !Boolean.TRUE.equals(rule.getEnabled())) {
            cancel(taskId, now);
            return;
        }
        AutoHoldResult result = autoHoldExecutor.tryAutoHold(task.getLotId(),
                "QTIME-T" + task.getId(), task.getId(),
                "Q-Time 硬超时: 规则#" + rule.getId() + " 待进站工序 " + task.getWaitingStepSeq());
        if (result.isFinal()) {
            markAfterHold(taskId, now, result);
            log.info("Q-Time 硬超时处置完成: lot={}, task={}, result={}",
                    task.getLotId(), task.getId(), result);
        } else {
            // 锁冲突/系统错误：重新入队，1 秒后重试（NFR-04 自动 Hold 成功率 100%）
            redissonClient.getScoredSortedSet(KEY_DELAY)
                    .add(toMillis(now.plusSeconds(1)), taskId + MEMBER_TIMEOUT_SUFFIX);
            log.warn("Q-Time 自动 Hold 暂未成功，已重新入队: lot={}, task={}, result={}",
                    task.getLotId(), task.getId(), result);
        }
    }

    /**
     * Hold 后的任务标记：
     * OK / IDEMPOTENT_DONE → EXPIRED（硬超时已处置）；LOT_NOT_WAITING → CANCELLED（不误标记）。
     * CAS 限定活跃态，扫描器并发/重放不覆盖终态。
     */
    private void markAfterHold(long taskId, LocalDateTime now, AutoHoldResult result) {
        QTimeTaskStatus target = result == AutoHoldResult.LOT_NOT_WAITING
                ? QTimeTaskStatus.CANCELLED : QTimeTaskStatus.EXPIRED;
        LambdaUpdateWrapper<QTimeTask> wrapper = new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getId, taskId)
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .set(QTimeTask::getStatus, target.name());
        if (target == QTimeTaskStatus.EXPIRED) {
            wrapper.set(QTimeTask::getTriggeredAt, now);
        } else {
            wrapper.set(QTimeTask::getCancelledAt, now);
        }
        taskMapper.update(null, wrapper);
    }

    private void cancel(long taskId, LocalDateTime now) {
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getId, taskId)
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .set(QTimeTask::getStatus, QTimeTaskStatus.CANCELLED.name())
                .set(QTimeTask::getCancelledAt, now));
    }

    private boolean isActive(String status) {
        return QTimeTaskStatus.REGISTERED.name().equals(status)
                || QTimeTaskStatus.WARNING.name().equals(status);
    }

    /** 双刻度投递：{taskId}:W → 预警到期，{taskId}:T → 硬超时到期 */
    private void addToDelayQueue(QTimeTask task) {
        RScoredSortedSet<String> delaySet = redissonClient.getScoredSortedSet(KEY_DELAY);
        delaySet.add(toMillis(task.getDueWarningAt()), task.getId() + MEMBER_WARNING_SUFFIX);
        delaySet.add(toMillis(task.getDueTimeoutAt()), task.getId() + MEMBER_TIMEOUT_SUFFIX);
    }

    private double toMillis(LocalDateTime time) {
        return time.atZone(ZONE).toInstant().toEpochMilli();
    }
}
