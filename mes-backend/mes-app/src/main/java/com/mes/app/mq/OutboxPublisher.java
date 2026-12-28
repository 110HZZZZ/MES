package com.mes.app.mq;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Outbox 投递器（决策 D4）：轮询 event_outbox 的 PENDING 事件发往 Kafka。
 *
 * 语义：至少一次送达；发送失败保留 PENDING 并累加重试计数，超过上限置 FAILED。
 * Kafka 不可用时事件留在本地表，主流程不受影响（NFR-05 降级设计）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final String TOPIC_LOT_STATUS = "lot.status.changed";
    private static final String TOPIC_QTIME_WARNING = "qtime.warning";
    private static final int MAX_RETRY = 10;

    private final EventOutboxMapper outboxMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;

    /** 按事件类型路由 topic：LOT_STATUS_CHANGED → lot.status.changed，QTIME_WARNING → qtime.warning */
    private String topicOf(String eventType) {
        return "QTIME_WARNING".equals(eventType) ? TOPIC_QTIME_WARNING : TOPIC_LOT_STATUS;
    }

    @Scheduled(fixedDelay = 1000)
    public void publishPending() {
        List<EventOutbox> pending = outboxMapper.selectList(new LambdaQueryWrapper<EventOutbox>()
                .eq(EventOutbox::getStatus, "PENDING")
                .orderByAsc(EventOutbox::getId)
                .last("LIMIT 100"));
        for (EventOutbox outbox : pending) {
            try {
                kafkaTemplate.send(topicOf(outbox.getEventType()), outbox.getAggregateId(), outbox.getPayload())
                        .get(3, TimeUnit.SECONDS);
                outbox.setStatus("SENT");
                outbox.setSentAt(LocalDateTime.now());
                outboxMapper.updateById(outbox);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                int retry = outbox.getRetryCount() + 1;
                outbox.setRetryCount(retry);
                if (retry >= MAX_RETRY) {
                    outbox.setStatus("FAILED");
                }
                outboxMapper.updateById(outbox);
                log.warn("Outbox 投递失败: id={}, retry={}, reason={}",
                        outbox.getId(), retry, e.getMessage());
            }
        }
    }
}
