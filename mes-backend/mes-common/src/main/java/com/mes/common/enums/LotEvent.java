package com.mes.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 状态机事件（状态机设计 §3 转移表 T1~T9）
 */
@Getter
@AllArgsConstructor
public enum LotEvent {

    RELEASE("T1", "投料"),
    TRACK_IN("T2", "进站"),
    TRACK_OUT("T3/T4", "出站"),
    HOLD("T5/T6", "暂扣"),
    RELEASE_HOLD("T7", "放行"),
    SPLIT("T8", "分批"),
    MERGE("T9", "合批");

    /** 对应转移表编号 */
    private final String transitionNo;
    private final String description;
}
