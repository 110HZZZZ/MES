package com.mes.qtime.service;

import java.time.LocalDateTime;

/**
 * Q-Time 监控引擎对外契约（FR-04）。
 *
 * 闭环时序（D3 先落库再投递）：
 *   过账事务内 registerTask 落库（REGISTERED）→ dispatchPending 投递 Redis ZSet
 *   → 调度器每秒 scanDue 到点触发（预警 ≤1s / 硬超时自动 Hold ≤2s）
 *   → scanFallback 周期兜底（Redis 丢失不漏 Hold）→ 离开等待时 cancelTask。
 */
public interface QTimeService {

    /** 与状态转移同事务调用：按规则计算阈值并落库（REGISTERED） */
    void registerTask(String lotId, Long routeId, Integer routeVersion,
                      Integer waitingStepSeq, LocalDateTime now);

    /** 离开等待（TrackIn/Hold/完工）时取消未到期任务（FR-04-5，已到期任务留给超时处置） */
    void cancelTask(String lotId, Integer waitingStepSeq, LocalDateTime now);

    /** 投递器：将 REGISTERED 任务写入 Redis ZSet 延迟队列（预警/超时双刻度）并标记 dispatched */
    int dispatchPending(int batchSize);

    /** 主扫描器：弹出 ZSet 到期刻度，触发预警（REGISTERED→WARNING）或自动 Hold（→EXPIRED） */
    int scanDue(LocalDateTime now);

    /** 兜底扫描器：直接按表扫描到期任务，Redis 数据丢失时保证不漏触发 */
    int scanFallback(LocalDateTime now);

    /** 重建：将全部活跃任务重新投递 Redis ZSet（Redis 故障恢复 / 手工补偿） */
    int rebuild();
}
