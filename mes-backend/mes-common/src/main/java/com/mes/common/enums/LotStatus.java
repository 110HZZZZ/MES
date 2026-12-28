package com.mes.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Lot 状态（状态机设计 §2，表 lot.status）
 */
@Getter
@AllArgsConstructor
public enum LotStatus {

    CREATED("已创建"),
    WAITING("待加工"),
    PROCESSING("加工中"),
    HELD("暂扣"),
    DONE("完工");

    private final String description;
}
