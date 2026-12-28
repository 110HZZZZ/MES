package com.mes.fsm.core;

import com.mes.common.api.ErrorCode;
import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import com.mes.common.exception.BizException;

import java.util.HashMap;
import java.util.Map;

/**
 * 转移表驱动的默认状态机实现：
 * 按 (源状态, 事件) 取候选列表，逐个评估守卫，首个通过者即目标状态。
 */
public class DefaultLotStateMachine implements LotStateMachine {

    private final Map<String, TransitionGuard> guards = new HashMap<>();

    public DefaultLotStateMachine() {
        // 内置守卫：T3/T4 出站分流
        guards.put(TransitionRegistry.GUARD_HAS_NEXT_STEP,
                lot -> lot.currentStepSeq() != null && lot.routeStepCount() != null
                        && lot.currentStepSeq() < lot.routeStepCount());
        guards.put(TransitionRegistry.GUARD_IS_LAST_STEP,
                lot -> lot.currentStepSeq() != null && lot.routeStepCount() != null
                        && lot.currentStepSeq() >= lot.routeStepCount());
    }

    /** 扩展点：注册自定义守卫（NFR-07） */
    public void registerGuard(String name, TransitionGuard guard) {
        guards.put(name, guard);
    }

    @Override
    public TransitionResult fire(String lotId, String status, LotEvent event,
                                 TransitionGuard.LotSnapshot snapshot) {
        LotStatus from = LotStatus.valueOf(status);
        var candidates = TransitionRegistry.candidates(from, event);
        if (candidates.isEmpty()) {
            return TransitionResult.reject(from,
                    "非法转移: " + from + " + " + event + " (lot=" + lotId + ")");
        }
        for (TransitionCandidate candidate : candidates) {
            if (candidate.guardName() == null) {
                return TransitionResult.allow(from, candidate.target());
            }
            TransitionGuard guard = guards.get(candidate.guardName());
            if (guard != null && guard.test(snapshot)) {
                return TransitionResult.allow(from, candidate.target());
            }
        }
        // 有候选但守卫全部未通过（如末道工序还试图进下一队列）
        throw new BizException(ErrorCode.LOT_STATE_INVALID,
                "转移守卫未通过: " + from + " + " + event + " (lot=" + lotId + ")");
    }
}
