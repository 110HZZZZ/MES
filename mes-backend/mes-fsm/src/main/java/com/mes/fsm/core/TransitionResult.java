package com.mes.fsm.core;

import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;

/**
 * 转移合法性判定结果。
 */
public record TransitionResult(boolean allowed,
                               LotStatus fromStatus,
                               LotStatus toStatus,
                               String message) {

    public static TransitionResult allow(LotStatus from, LotStatus to) {
        return new TransitionResult(true, from, to, null);
    }

    public static TransitionResult reject(LotStatus from, String message) {
        return new TransitionResult(false, from, null, message);
    }
}
