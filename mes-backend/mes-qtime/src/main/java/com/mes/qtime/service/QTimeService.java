package com.mes.qtime.service;

import java.time.LocalDateTime;

/**
 * Q-Time 监控引擎对外契约（FR-04）。
 *
 * 时序：过账事务内 registerTask 落库 → dispatchPending 投递 Redis ZSet
 *      → 到点扫描 scanDue 触发预警/自动 Hold → 离开等待时 cancelTask。
 */
public interface QTimeService {

    /** 与状态转移同事务调用：按规则计算阈值并落库（REGISTERED） */
    void registerTask(String lotId, Long routeId, Integer routeVersion,
                      Integer waitingStepSeq, LocalDateTime now);

    /** 离开等待（TrackIn/Hold/完工）时取消未触发任务 */
    void cancelTask(String lotId, Integer waitingStepSeq, LocalDateTime now);

    /** 投递器：将 REGISTERED 任务写入 Redis 延迟队列并标记 dispatched */
    int dispatchPending(int batchSize);

    /** 扫描器：处理到期任务——预警阈值发 qtime.warning，硬超时触发自动 Hold */
    int scanDue(LocalDateTime now);
}
