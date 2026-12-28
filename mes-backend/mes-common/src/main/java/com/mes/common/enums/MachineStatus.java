package com.mes.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 机台状态（SEMI E10 设备状态分类，表 machine.status）
 */
@Getter
@AllArgsConstructor
public enum MachineStatus {

    RUN("生产中"),
    IDLE("空闲"),
    DOWN("故障停机"),
    PM("预防性维护");

    private final String description;

    /** 是否允许进站（防呆规则 2：仅 Run/Idle 可进站） */
    public boolean trackInAllowed() {
        return this == RUN || this == IDLE;
    }
}
