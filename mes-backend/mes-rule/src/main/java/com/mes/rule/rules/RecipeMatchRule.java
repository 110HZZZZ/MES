package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import com.mes.rule.core.TrackInRule;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 规则 3：Recipe 一致性比对（§4-3，核心防呆项）——
 * Lot 当前工序绑定 Recipe 必须与机台装载 Recipe 一致（版本级：code#version）
 */
@Component
public class RecipeMatchRule implements TrackInRule {

    @Override
    public int order() {
        return 3;
    }

    @Override
    public String name() {
        return "Recipe一致性比对";
    }

    @Override
    public RuleResult check(TrackInContext context) {
        if (Objects.equals(context.getExpectedRecipe(), context.getLoadedRecipe())) {
            return RuleResult.pass();
        }
        return RuleResult.fail(ErrorCode.RECIPE_MISMATCH);
    }
}
