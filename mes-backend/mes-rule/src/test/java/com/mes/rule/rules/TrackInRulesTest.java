package com.mes.rule.rules;

import com.mes.common.api.ErrorCode;
import com.mes.common.enums.MachineStatus;
import com.mes.rule.core.RuleResult;
import com.mes.rule.core.TrackInContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 防呆规则单测（§4 规则 1~5）
 */
class TrackInRulesTest {

    private final StatePrecheckRule stateRule = new StatePrecheckRule();
    private final MachineStatusRule machineRule = new MachineStatusRule();
    private final RecipeMatchRule recipeRule = new RecipeMatchRule();
    private final CapacityRule capacityRule = new CapacityRule();
    private final QTimeExpiredRule qtimeRule = new QTimeExpiredRule();

    private TrackInContext context() {
        return TrackInContext.builder()
                .lotId("L001").lotStatus("WAITING").currentStepSeq(2).prevStepCompleted(true)
                .machineId(1L).machineStatus(MachineStatus.IDLE)
                .machineMaxQty(2).machineCurrentQty(1)
                .expectedRecipe("RCP-A#1").loadedRecipe("RCP-A#1")
                .qtimeExpired(false)
                .build();
    }

    @Test
    void all_rules_pass_on_valid_context() {
        TrackInContext ctx = context();
        assertTrue(stateRule.check(ctx).isPassed());
        assertTrue(machineRule.check(ctx).isPassed());
        assertTrue(recipeRule.check(ctx).isPassed());
        assertTrue(capacityRule.check(ctx).isPassed());
        assertTrue(qtimeRule.check(ctx).isPassed());
    }

    @Test
    void state_rule_rejects_non_waiting_lot() {
        RuleResult result = stateRule.check(context().toBuilder()
                .lotStatus("CREATED").build());
        assertEquals(ErrorCode.LOT_STATE_INVALID, result.getErrorCode());
    }

    @Test
    void state_rule_rejects_incomplete_prev_step() {
        assertEquals(ErrorCode.LOT_STATE_INVALID, stateRule.check(context().toBuilder()
                .prevStepCompleted(false).build()).getErrorCode());
    }

    @Test
    void machine_rule_rejects_down_and_pm() {
        for (MachineStatus status : new MachineStatus[]{MachineStatus.DOWN, MachineStatus.PM}) {
            assertEquals(ErrorCode.MACHINE_NOT_AVAILABLE, machineRule.check(context().toBuilder()
                    .machineStatus(status).build()).getErrorCode());
        }
        assertEquals(ErrorCode.MACHINE_NOT_AVAILABLE, machineRule.check(context().toBuilder()
                .machineStatus(null).build()).getErrorCode());
    }

    @Test
    void recipe_rule_rejects_mismatch() {
        assertEquals(ErrorCode.RECIPE_MISMATCH, recipeRule.check(context().toBuilder()
                .loadedRecipe("RCP-B#1").build()).getErrorCode());
        assertEquals(ErrorCode.RECIPE_MISMATCH, recipeRule.check(context().toBuilder()
                .loadedRecipe(null).build()).getErrorCode());
    }

    @Test
    void capacity_rule_rejects_full_machine() {
        assertEquals(ErrorCode.MACHINE_CAPACITY_FULL, capacityRule.check(context().toBuilder()
                .machineCurrentQty(2).build()).getErrorCode());
    }

    @Test
    void qtime_rule_rejects_expired_lot() {
        assertEquals(ErrorCode.QTIME_EXPIRED, qtimeRule.check(context().toBuilder()
                .qtimeExpired(true).build()).getErrorCode());
    }

    @Test
    void rules_have_documented_order() {
        assertEquals(1, stateRule.order());
        assertEquals(2, machineRule.order());
        assertEquals(3, recipeRule.order());
        assertEquals(4, capacityRule.order());
        assertEquals(5, qtimeRule.order());
    }
}
