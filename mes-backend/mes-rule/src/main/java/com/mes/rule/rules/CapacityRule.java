package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRule;
import org.springframework.stereotype.Component;

/**
 * 规则 4：容量预校验（§4-4）——应用层快查；
 * 最终裁决由过账事务内的容量条件原子更新保证（NFR-03）
 */
@Component
public class CapacityRule implements TrackInRule {

    @Override
    public int order() {
        return 4;
    }

    @Override
    public String name() {
        return "机台容量校验";
    }

    @Override
    public RuleResult check(TrackInContext context) {
        Integer max = context.getMachineMaxQty();
        Integer current = context.getMachineCurrentQty();
        if (max == null || current == null || current >= max) {
            return RuleResult.fail(ErrorCode.MACHINE_CAPACITY_FULL);
        }
        return RuleResult.pass();
    }
}
