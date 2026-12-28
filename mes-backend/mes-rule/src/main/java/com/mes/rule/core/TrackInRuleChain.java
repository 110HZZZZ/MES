package com.mes.rule.core;

import com.mes.common.exception.BizException;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * 短路式规则链：任一规则失败立即抛出对应错误码，后续规则不执行。
 */
@Component
public class TrackInRuleChain {

    private final List<TrackInRule> rules;

    public TrackInRuleChain(List<TrackInRule> rules) {
        this.rules = rules.stream()
                .sorted(Comparator.comparingInt(TrackInRule::order))
                .toList();
    }

    public void fire(TrackInContext context) {
        for (TrackInRule rule : rules) {
            RuleResult result = rule.check(context);
            if (!result.isPassed()) {
                throw new BizException(result.getErrorCode(),
                        "进站校验失败 [" + rule.name() + "]");
            }
        }
    }
}
