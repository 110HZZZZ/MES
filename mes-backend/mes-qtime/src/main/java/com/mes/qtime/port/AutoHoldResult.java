package com.mes.qtime.port;

/**
 * Q-Time 自动 Hold 执行结果（FR-04-4）。
 * 端口归 mes-qtime，实现在装配层（mes-app）桥接 PostingService，避免模块反向依赖。
 */
public enum AutoHoldResult {

    /** 自动 Hold 成功 */
    OK("自动暂扣成功"),

    /** 同一 requestId 已执行过（扫描器崩溃后重放的幂等结果） */
    IDEMPOTENT_DONE("已执行过，幂等返回"),

    /** 批次已不在等待态（人工先 Hold / 已过站），放弃自动 Hold，不双 Hold */
    LOT_NOT_WAITING("批次已离开等待态，放弃自动暂扣"),

    /** 分布式锁冲突，留在队列下轮重试 */
    LOCK_CONFLICT("批次锁冲突，待重试"),

    /** 其他系统错误，留在队列下轮重试 */
    ERROR("系统错误，待重试");

    private final String description;

    AutoHoldResult(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    /** 是否为终态（无需再重试） */
    public boolean isFinal() {
        return this == OK || this == IDEMPOTENT_DONE || this == LOT_NOT_WAITING;
    }
}
