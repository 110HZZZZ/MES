package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRule;
import org.springframework.stereotype.Component;

/**
 * 规则 5：Q-Time 校验（§4-5）——存在未处置硬超时任务时拒绝进站
 */
@Component
public class QTimeExpiredRule implements TrackInRule {

    @Override
    public int order() {
        return 5;
    }

    @Override
    public String name() {
        return "Q-Time超时校验";
    }

    @Override
    public RuleResult check(TrackInContext context) {
        return Boolean.TRUE.equals(context.getQtimeExpired())
                ? RuleResult.fail(ErrorCode.QTIME_EXPIRED)
                : RuleResult.pass();
    }
}
