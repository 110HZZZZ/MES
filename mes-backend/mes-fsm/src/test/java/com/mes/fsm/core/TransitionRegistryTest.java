package com.mes.fsm.core;

import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 转移表单测：以状态机设计 §3 转移表 T1~T9 为用例矩阵。
 */
class TransitionRegistryTest {

    @Test
    void t1_created_release_to_waiting() {
        var candidates = TransitionRegistry.candidates(LotStatus.CREATED, LotEvent.RELEASE);
        assertEquals(1, candidates.size());
        assertEquals(LotStatus.WAITING, candidates.get(0).target());
    }

    @Test
    void t2_waiting_trackin_to_processing() {
        var candidates = TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.TRACK_IN);
        assertEquals(1, candidates.size());
        assertEquals(LotStatus.PROCESSING, candidates.get(0).target());
    }

    @Test
    void t3_t4_trackout_has_two_candidates_with_guards() {
        var candidates = TransitionRegistry.candidates(LotStatus.PROCESSING, LotEvent.TRACK_OUT);
        assertEquals(2, candidates.size());
        assertEquals(LotStatus.WAITING, candidates.get(0).target());
        assertEquals(TransitionRegistry.GUARD_HAS_NEXT_STEP, candidates.get(0).guardName());
        assertEquals(LotStatus.DONE, candidates.get(1).target());
        assertEquals(TransitionRegistry.GUARD_IS_LAST_STEP, candidates.get(1).guardName());
    }

    @Test
    void t5_t6_hold_from_waiting_and_processing() {
        assertEquals(LotStatus.HELD,
                TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.HOLD).get(0).target());
        assertEquals(LotStatus.HELD,
                TransitionRegistry.candidates(LotStatus.PROCESSING, LotEvent.HOLD).get(0).target());
    }

    @Test
    void t7_release_hold_back_to_waiting() {
        assertEquals(LotStatus.WAITING,
                TransitionRegistry.candidates(LotStatus.HELD, LotEvent.RELEASE_HOLD).get(0).target());
    }

    @Test
    void t8_t9_split_merge_are_same_state_events() {
        assertEquals(LotStatus.WAITING,
                TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.SPLIT).get(0).target());
        assertEquals(LotStatus.WAITING,
                TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.MERGE).get(0).target());
    }

    @Test
    void illegal_transitions_have_no_candidates() {
        // DONE 为终态：任何事件均不可转移
        assertTrue(TransitionRegistry.candidates(LotStatus.DONE, LotEvent.TRACK_IN).isEmpty());
        assertTrue(TransitionRegistry.candidates(LotStatus.DONE, LotEvent.HOLD).isEmpty());
        // CREATED 不能直接进站
        assertTrue(TransitionRegistry.candidates(LotStatus.CREATED, LotEvent.TRACK_IN).isEmpty());
        // HELD 态禁止进站/出站/分批（NFR：HELD 禁止一切过账）
        assertTrue(TransitionRegistry.candidates(LotStatus.HELD, LotEvent.TRACK_IN).isEmpty());
        assertTrue(TransitionRegistry.candidates(LotStatus.HELD, LotEvent.TRACK_OUT).isEmpty());
        assertTrue(TransitionRegistry.candidates(LotStatus.HELD, LotEvent.SPLIT).isEmpty());
        // WAITING 不能直接出站/放行
        assertTrue(TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.TRACK_OUT).isEmpty());
        assertTrue(TransitionRegistry.candidates(LotStatus.WAITING, LotEvent.RELEASE_HOLD).isEmpty());
        // PROCESSING 不能进站/放行
        assertTrue(TransitionRegistry.candidates(LotStatus.PROCESSING, LotEvent.TRACK_IN).isEmpty());
        assertTrue(TransitionRegistry.candidates(LotStatus.PROCESSING, LotEvent.RELEASE_HOLD).isEmpty());
    }

    @Test
    void registry_is_immutable() {
        var candidates = TransitionRegistry.candidates(LotStatus.CREATED, LotEvent.RELEASE);
        assertFalse(candidates.isEmpty());
        org.junit.jupiter.api.Assertions.assertThrows(
                UnsupportedOperationException.class,
                () -> candidates.add(new TransitionCandidate(LotStatus.PROCESSING, null, "hack")));
    }
}
