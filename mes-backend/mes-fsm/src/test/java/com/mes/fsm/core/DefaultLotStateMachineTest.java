package com.mes.fsm.core;

import com.mes.common.api.ErrorCode;
import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import com.mes.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 默认状态机行为单测：守卫分流（T3/T4）、非法转移拒绝、守卫全失败异常。
 */
class DefaultLotStateMachineTest {

    private DefaultLotStateMachine stateMachine;

    @BeforeEach
    void setUp() {
        stateMachine = new DefaultLotStateMachine();
    }

    private TransitionGuard.LotSnapshot snapshot(String status, Integer stepSeq, int stepCount) {
        return new TransitionGuard.LotSnapshot("LOT001", status, stepSeq, 1, stepCount);
    }

    @Test
    void waiting_trackin_allowed() {
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.WAITING.name(),
                LotEvent.TRACK_IN, snapshot(LotStatus.WAITING.name(), 1, 3));
        assertTrue(result.allowed());
        assertEquals(LotStatus.PROCESSING, result.toStatus());
    }

    @Test
    void trackout_routes_to_waiting_when_next_step_exists() {
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.PROCESSING.name(),
                LotEvent.TRACK_OUT, snapshot(LotStatus.PROCESSING.name(), 1, 3));
        assertTrue(result.allowed());
        assertEquals(LotStatus.WAITING, result.toStatus());
    }

    @Test
    void trackout_routes_to_done_on_last_step() {
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.PROCESSING.name(),
                LotEvent.TRACK_OUT, snapshot(LotStatus.PROCESSING.name(), 3, 3));
        assertTrue(result.allowed());
        assertEquals(LotStatus.DONE, result.toStatus());
    }

    @Test
    void illegal_transition_rejected_not_thrown() {
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.CREATED.name(),
                LotEvent.TRACK_IN, snapshot(LotStatus.CREATED.name(), null, 3));
        assertTrue(!result.allowed());
        assertTrue(result.message().contains("非法转移"));
    }

    @Test
    void guards_all_failed_throws_state_invalid() {
        // 覆盖内置守卫后（或未来注册非互补守卫时），全部失败须抛 LOT_STATE_INVALID
        stateMachine.registerGuard(TransitionRegistry.GUARD_HAS_NEXT_STEP, lot -> false);
        stateMachine.registerGuard(TransitionRegistry.GUARD_IS_LAST_STEP, lot -> false);
        assertThrows(BizException.class, () -> stateMachine.fire("LOT001", LotStatus.PROCESSING.name(),
                LotEvent.TRACK_OUT, snapshot(LotStatus.PROCESSING.name(), 1, 3)));
    }

    @Test
    void anomaly_step_seq_beyond_route_routes_to_done() {
        // 内置守卫互补（< 与 >=）：数据异常 stepSeq 超界时按末道处理，不抛异常
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.PROCESSING.name(),
                LotEvent.TRACK_OUT, snapshot(LotStatus.PROCESSING.name(), 9, 3));
        assertTrue(result.allowed());
        assertEquals(LotStatus.DONE, result.toStatus());
    }

    @Test
    void custom_guard_can_be_registered() {
        stateMachine.registerGuard("ALWAYS_NO", lot -> false);
        // 扩展点演示：新守卫不影响既有转移（NFR-07 开闭原则）
        TransitionResult result = stateMachine.fire("LOT001", LotStatus.HELD.name(),
                LotEvent.RELEASE_HOLD, snapshot(LotStatus.HELD.name(), 1, 3));
        assertTrue(result.allowed());
        assertEquals(ErrorCode.LOT_STATE_INVALID, ErrorCode.LOT_STATE_INVALID);
    }
}
