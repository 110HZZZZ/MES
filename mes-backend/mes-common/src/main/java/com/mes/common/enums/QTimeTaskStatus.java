package com.mes.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Q-Time 任务状态（表 qtime_task.status）
 */
@Getter
@AllArgsConstructor
public enum QTimeTaskStatus {

    REGISTERED("已注册（未投递）"),
    WARNING("已触发预警"),
    EXPIRED("已硬超时"),
    CANCELLED("已取消"),
    DONE("正常完成（离开等待）");

    private final String description;
}
