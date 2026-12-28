package com.mes.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Hold 来源（表 hold_record.source）
 */
@Getter
@AllArgsConstructor
public enum HoldSource {

    MANUAL("人工暂扣"),
    AUTO_QTIME("Q-Time 硬超时自动暂扣");

    private final String description;
}
