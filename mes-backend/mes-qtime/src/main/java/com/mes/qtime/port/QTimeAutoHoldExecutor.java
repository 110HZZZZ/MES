package com.mes.qtime.port;

/**
 * 自动 Hold 执行端口（FR-04-4 / NFR-04）。
 *
 * mes-qtime 只负责"判定硬超时"，实际 Hold 必须走过账引擎
 * （Redis 锁 + 状态机 + 乐观锁 + hold_record），与人工操作并发时结果一致（不双 Hold）。
 * 实现由装配层（mes-app）注入，桥接 PostingService.hold。
 */
public interface QTimeAutoHoldExecutor {

    /**
     * 对硬超时批次执行系统自动暂扣。
     *
     * @param lotId        批次编号
     * @param requestId    幂等 ID（固定为 QTIME-T{taskId}，重放不双 Hold）
     * @param qtimeTaskId  Q-Time 任务 ID（回填 hold_record.qtime_task_id）
     * @param reasonDetail 原因说明（规则/工序区间信息）
     * @return 执行结果；非终态结果由扫描器下轮重试
     */
    AutoHoldResult tryAutoHold(String lotId, String requestId, Long qtimeTaskId, String reasonDetail);
}
