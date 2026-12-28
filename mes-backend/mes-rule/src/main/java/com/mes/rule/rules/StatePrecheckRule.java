package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.common.enums.LotStatus;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRule;
import org.springframework.stereotype.Component;

/**
 * 规则 1：状态前置校验——Lot 须处于 WAITING 且前置工序已完成（§4-1，状态机的双保险）
 */
@Component
public class StatePrecheckRule implements TrackInRule {

    @Override
    public int order() {
        return 1;
    }

    @Override
    public String name() {
        return "状态前置校验";
    }

    @Override
    public RuleResult check(TrackInContext context) {
        boolean ok = LotStatus.WAITING.name().equals(context.getLotStatus())
                && Boolean.TRUE.equals(context.getPrevStepCompleted());
        return ok ? RuleResult.pass() : RuleResult.fail(ErrorCode.LOT_STATE_INVALID);
    }
}
