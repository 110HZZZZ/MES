package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRule;
import org.springframework.stereotype.Component;

/**
 * 规则 2：机台状态校验——仅 Run/Idle 可进站（§4-2，SEMI E10）
 */
@Component
public class MachineStatusRule implements TrackInRule {

    @Override
    public int order() {
        return 2;
    }

    @Override
    public String name() {
        return "机台状态校验";
    }

    @Override
    public RuleResult check(TrackInContext context) {
        if (context.getMachineStatus() == null || !context.getMachineStatus().trackInAllowed()) {
            return RuleResult.fail(ErrorCode.MACHINE_NOT_AVAILABLE);
        }
        return RuleResult.pass();
    }
}
