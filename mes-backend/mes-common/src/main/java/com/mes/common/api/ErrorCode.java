package com.mes.common.api;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 业务错误码（与状态机设计 §4 错误码对齐）
 */
@Getter
@AllArgsConstructor
public enum ErrorCode {

    OK("00000", "成功"),
    SYSTEM_ERROR("A0001", "系统内部错误"),

    LOT_NOT_FOUND("B0101", "批次不存在"),
    LOT_STATE_INVALID("B0102", "批次状态不允许该操作"),
    LOT_LOCK_CONFLICT("B0103", "批次正在处理中，请稍后重试"),
    LOT_VERSION_CONFLICT("B0104", "并发冲突，请重试"),
    IDEMPOTENT_REJECT("B0105", "重复请求已被拒绝"),

    MACHINE_NOT_FOUND("B0201", "机台不存在"),
    MACHINE_NOT_AVAILABLE("B0202", "机台不可用（状态非 Run/Idle）"),
    MACHINE_CAPACITY_FULL("B0203", "机台容量已满"),

    RECIPE_MISMATCH("B0301", "Recipe 不一致"),
    QTIME_EXPIRED("B0401", "Q-Time 已硬超时，须先走超时处置流程"),

    DATA_NOT_FOUND("B0901", "数据不存在"),
    DUPLICATE_CODE("B0902", "编码已存在"),
    CONCURRENT_CONFLICT("B0903", "并发冲突，请重试"),
    ROUTE_IN_USE("B0904", "工艺路线已被批次引用，修改须升级版本"),
    PARAM_INVALID("B0905", "参数校验失败");

    private final String code;
    private final String message;
}
