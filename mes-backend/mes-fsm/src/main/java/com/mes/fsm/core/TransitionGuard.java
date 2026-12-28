package com.mes.fsm.core;

/**
 * 转移守卫：决定同一 (源状态, 事件) 下多个候选目标状态的取舍。
 * 例：T3/T4 共用 TRACK_OUT 事件，由 HAS_NEXT_STEP / IS_LAST_STEP 守卫分流。
 */
@FunctionalInterface
public interface TransitionGuard {

    boolean test(LotSnapshot lot);

    /** 转移评估时对 Lot 的只读快照，避免守卫直接依赖持久层 */
    record LotSnapshot(String lotId, String status, Integer currentStepSeq,
                       Integer routeVersion, Integer routeStepCount) {
    }
}
