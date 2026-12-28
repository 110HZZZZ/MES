package com.mes.qtime.port;

import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.entity.QTimeTask;

/**
 * 预警消息发布端口（FR-04-3）。
 * 实现走 event_outbox（D4）→ Kafka topic qtime.warning，
 * Kafka 不可用时事件留本地表，不影响扫描主流程（NFR-05 降级）。
 */
public interface QTimeWarningPublisher {

    /** 预警事件投递（outbox 模式） */
    void publishWarning(QTimeTask task, QTimeRule rule);
}
