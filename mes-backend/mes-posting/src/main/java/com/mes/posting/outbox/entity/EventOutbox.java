package com.mes.posting.outbox.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Kafka 事件待发表（表 event_outbox，Outbox 模式 / 决策 D4）：
 * 过账事务内写入本表，事务提交后由投递器发 Kafka，成功置 SENT，失败留表补偿。
 */
@Data
@TableName("event_outbox")
public class EventOutbox {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件类型: LOT_STATUS_CHANGED / QTIME_WARNING 等 */
    private String eventType;

    /** 聚合根业务 ID（如 lot_id） */
    private String aggregateId;

    private String payload;

    /** 状态: PENDING/SENT/FAILED */
    private String status;

    private Integer retryCount;

    private LocalDateTime createdAt;
    private LocalDateTime sentAt;
}
