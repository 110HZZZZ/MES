package com.mes.qtime.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mes.common.enums.QTimeTaskStatus;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.mapper.QTimeRuleMapper;
import com.mes.qtime.mapper.QTimeTaskMapper;
import com.mes.qtime.service.QTimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Q-Time 服务实现。
 * 迭代 2 范围：任务落库（与过账同事务）+ 取消；投递 Redis 与到点扫描在迭代 4 实现。
 */
@Service
@RequiredArgsConstructor
public class QTimeServiceImpl implements QTimeService {

    private final QTimeTaskMapper taskMapper;
    private final QTimeRuleMapper ruleMapper;

    /**
     * 与状态转移同事务落库（D3）。注意：调用方处于过账事务内，
     * 这里必须 PROPAGATION_REQUIRED 加入同一事务，保证"转移成功则任务必落库"。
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

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void cancelTask(String lotId, Integer waitingStepSeq, LocalDateTime now) {
        taskMapper.update(null, new LambdaUpdateWrapper<QTimeTask>()
                .eq(QTimeTask::getLotId, lotId)
                .eq(QTimeTask::getWaitingStepSeq, waitingStepSeq)
                .in(QTimeTask::getStatus, List.of(
                        QTimeTaskStatus.REGISTERED.name(), QTimeTaskStatus.WARNING.name()))
                .set(QTimeTask::getStatus, QTimeTaskStatus.CANCELLED.name())
                .set(QTimeTask::getCancelledAt, now));
    }

    /** TODO(迭代4): 将 REGISTERED 任务投递 Redis ZSet 并标记 dispatched */
    @Override
    public int dispatchPending(int batchSize) {
        return 0;
    }

    /** TODO(迭代4): 预警阈值发 qtime.warning；硬超时经锁 + HOLD 事件自动 Hold */
    @Override
    public int scanDue(LocalDateTime now) {
        return 0;
    }
}
