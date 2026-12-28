package com.mes.app.qtime;

import com.mes.qtime.service.QTimeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Q-Time 引擎调度器（FR-04 / NFR-04）。
 *
 * 三条通道：
 *   1. dispatchPending — REGISTERED 任务投递 Redis ZSet（1s 一轮）
 *   2. scanDue — ZSet 到期刻度弹出：预警 ≤1s、自动 Hold ≤2s（主通道，低延迟）
 *   3. scanFallback — 每 10s 直查任务表补偿（Redis 丢失不漏触发，正确性兜底）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QTimeScheduler {

    /** 兜底扫描周期（秒）：Redis 数据丢失场景下的最大漏检窗口 */
    private static final int FALLBACK_EVERY_TICKS = 10;

    private final QTimeService qTimeService;

    /** 供集成测试关闭，保证时钟模拟的确定性 */
    @Value("${mes.qtime.scheduler.enabled:true}")
    private boolean enabled;

    private int tick = 0;

    @Scheduled(fixedDelay = 1000)
    public void run() {
        if (!enabled) {
            return;
        }
        tick++;
        try {
            LocalDateTime now = LocalDateTime.now();
            int dispatched = qTimeService.dispatchPending(200);
            int triggered = qTimeService.scanDue(now);
            if (dispatched > 0 || triggered > 0) {
                log.debug("Q-Time 调度: tick={}, dispatched={}, triggered={}", tick, dispatched, triggered);
            }
            if (tick % FALLBACK_EVERY_TICKS == 0) {
                int fallback = qTimeService.scanFallback(LocalDateTime.now());
                if (fallback > 0) {
                    log.warn("Q-Time 兜底扫描触发 {} 个到期任务（ZSet 主通道可能存在积压/丢失）", fallback);
                }
            }
        } catch (Exception e) {
            log.error("Q-Time 调度轮异常，下轮继续", e);
        }
    }
}
