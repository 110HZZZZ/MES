package com.mes.app.config;

import com.mes.common.api.ApiResponse;
import com.mes.common.api.ErrorCode;
import com.mes.posting.dto.HoldRequest;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import com.mes.posting.service.PostingService;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.port.AutoHoldResult;
import com.mes.qtime.port.QTimeAutoHoldExecutor;
import com.mes.qtime.port.QTimeWarningPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * Q-Time 端口装配（DIP，同 RouteReferenceChecker 模式）：
 * mes-qtime 定义端口，mes-app 桥接过账引擎与 Outbox，避免模块反向依赖。
 *
 * PostingService ↔ QTimeServiceImpl 存在合法业务环（过账注册任务 / 超时回调过账），
 * 用 ObjectProvider 延迟解析打破 Bean 装配环：自动 Hold 仅在扫描线程运行期调用，
 * 此时上下文已就绪。
 */
@Configuration
@RequiredArgsConstructor
public class QTimeConfiguration {

    private final EventOutboxMapper outboxMapper;

    /**
     * 自动 Hold 执行器（FR-04-4）：桥接 PostingService.hold，
     * 复用 Redis 锁 + 状态机 + 乐观锁 + 幂等键，与人工操作并发时结果一致（不双 Hold）。
     */
    @Bean
    public QTimeAutoHoldExecutor qTimeAutoHoldExecutor(
            @Lazy ObjectProvider<PostingService> postingServiceProvider) {
        return (lotId, requestId, qtimeTaskId, reasonDetail) -> {
            try {
                ApiResponse<Void> resp = postingServiceProvider.getObject()
                        .hold(lotId, new HoldRequest(
                                "AUTO_QTIME", "QTIME_TIMEOUT", reasonDetail, requestId, "SYSTEM", qtimeTaskId));
                return mapResult(resp.getCode());
            } catch (com.mes.common.exception.BizException e) {
                // 状态机非法转移 / 幂等拒绝等以异常形式抛出，统一映射
                return mapResult(e.getErrorCode().getCode());
            }
        };
    }

    private AutoHoldResult mapResult(String code) {
        if (ErrorCode.OK.getCode().equals(code)) {
            return AutoHoldResult.OK;
        }
        return switch (code) {
            // 幂等键命中：此前扫描轮已执行成功（崩溃重放场景）
            case "B0105" -> AutoHoldResult.IDEMPOTENT_DONE;
            // 批次已离开等待态（人工先 Hold / 已过站）：不双 Hold，放弃
            case "B0102" -> AutoHoldResult.LOT_NOT_WAITING;
            case "B0103", "B0104" -> AutoHoldResult.LOCK_CONFLICT;
            default -> AutoHoldResult.ERROR;
        };
    }

    /**
     * 预警发布器（FR-04-3）：走 event_outbox（D4）→ Kafka topic qtime.warning，
     * Kafka 不可用时留表补偿，不影响扫描主流程（NFR-05）。
     */
    @Bean
    public QTimeWarningPublisher qTimeWarningPublisher() {
        return (QTimeTask task, QTimeRule rule) -> {
            EventOutbox outbox = new EventOutbox();
            outbox.setEventType("QTIME_WARNING");
            outbox.setAggregateId(task.getLotId());
            outbox.setPayload("{\"lotId\":\"" + task.getLotId()
                    + "\",\"taskId\":" + task.getId()
                    + ",\"ruleId\":" + rule.getId()
                    + ",\"routeId\":" + rule.getRouteId()
                    + ",\"routeVersion\":" + rule.getRouteVersion()
                    + ",\"waitingStepSeq\":" + task.getWaitingStepSeq()
                    + ",\"warningMinutes\":" + rule.getWarningMinutes()
                    + ",\"timeoutMinutes\":" + rule.getTimeoutMinutes()
                    + ",\"dueWarningAt\":\"" + task.getDueWarningAt()
                    + "\",\"dueTimeoutAt\":\"" + task.getDueTimeoutAt() + "\"}");
            outbox.setStatus("PENDING");
            outbox.setRetryCount(0);
            outboxMapper.insert(outbox);
        };
    }
}
