package com.mes.qtime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ErrorCode;
import com.mes.common.exception.BizException;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.mapper.QTimeRuleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Q-Time 规则维护（FR-04-1）：按 路线版本 + 工序区间 配置预警与硬超时阈值。
 * 唯一键 (route_id, route_version, from_step_seq, to_step_seq)；
 * 数据库 CHECK 约束 timeout_minutes > warning_minutes 兜底。
 */
@Service
@RequiredArgsConstructor
public class QTimeRuleService {

    private final QTimeRuleMapper ruleMapper;

    public Page<QTimeRule> page(long pageNum, long pageSize, Long routeId, Integer routeVersion) {
        return ruleMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<QTimeRule>()
                        .eq(routeId != null, QTimeRule::getRouteId, routeId)
                        .eq(routeVersion != null, QTimeRule::getRouteVersion, routeVersion)
                        .orderByAsc(QTimeRule::getRouteId)
                        .orderByAsc(QTimeRule::getToStepSeq));
    }

    public QTimeRule getById(Long id) {
        QTimeRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "Q-Time 规则不存在: " + id);
        }
        return rule;
    }

    @Transactional
    public QTimeRule create(QTimeRule rule) {
        validate(rule);
        rule.setId(null);
        rule.setEnabled(rule.getEnabled() == null || rule.getEnabled());
        rule.setCreatedAt(LocalDateTime.now());
        rule.setUpdatedAt(LocalDateTime.now());
        requireUnique(rule);
        ruleMapper.insert(rule);
        return rule;
    }

    @Transactional
    public void update(Long id, QTimeRule patch) {
        QTimeRule existing = getById(id);
        validate(patch);
        existing.setRouteId(patch.getRouteId());
        existing.setRouteVersion(patch.getRouteVersion());
        existing.setFromStepSeq(patch.getFromStepSeq());
        existing.setToStepSeq(patch.getToStepSeq());
        existing.setWarningMinutes(patch.getWarningMinutes());
        existing.setTimeoutMinutes(patch.getTimeoutMinutes());
        if (patch.getEnabled() != null) {
            existing.setEnabled(patch.getEnabled());
        }
        existing.setUpdatedAt(LocalDateTime.now());
        requireUnique(existing, id);
        ruleMapper.updateById(existing);
    }

    /** 启用/停用：变更对存量 Lot 下一轮扫描生效（FR-04-1 验收标准） */
    @Transactional
    public void changeEnabled(Long id, boolean enabled) {
        getById(id);
        ruleMapper.update(null, new LambdaUpdateWrapper<QTimeRule>()
                .set(QTimeRule::getEnabled, enabled)
                .set(QTimeRule::getUpdatedAt, LocalDateTime.now())
                .eq(QTimeRule::getId, id));
    }

    @Transactional
    public void delete(Long id) {
        getById(id);
        ruleMapper.deleteById(id);
    }

    private void validate(QTimeRule rule) {
        if (rule.getRouteId() == null || rule.getRouteVersion() == null
                || rule.getFromStepSeq() == null || rule.getToStepSeq() == null
                || rule.getWarningMinutes() == null || rule.getTimeoutMinutes() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "路线/版本/起止工序/预警与超时阈值均不可为空");
        }
        if (rule.getFromStepSeq() < 1 || rule.getToStepSeq() < 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工序序号须从 1 开始");
        }
        if (rule.getWarningMinutes() < 0 || rule.getTimeoutMinutes() < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "阈值不可为负数");
        }
        if (rule.getTimeoutMinutes() <= rule.getWarningMinutes()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "硬超时阈值必须大于预警阈值（数据库 CHECK: timeout_minutes > warning_minutes）");
        }
    }

    private void requireUnique(QTimeRule rule) {
        requireUnique(rule, null);
    }

    private void requireUnique(QTimeRule rule, Long excludeId) {
        Long count = ruleMapper.selectCount(new LambdaQueryWrapper<QTimeRule>()
                .eq(QTimeRule::getRouteId, rule.getRouteId())
                .eq(QTimeRule::getRouteVersion, rule.getRouteVersion())
                .eq(QTimeRule::getFromStepSeq, rule.getFromStepSeq())
                .eq(QTimeRule::getToStepSeq, rule.getToStepSeq())
                .ne(excludeId != null, QTimeRule::getId, excludeId));
        if (count > 0) {
            throw new BizException(ErrorCode.DUPLICATE_CODE,
                    "该路线版本的工序区间已配置 Q-Time 规则: route=" + rule.getRouteId()
                            + " v" + rule.getRouteVersion()
                            + " " + rule.getFromStepSeq() + "→" + rule.getToStepSeq());
        }
    }
}
