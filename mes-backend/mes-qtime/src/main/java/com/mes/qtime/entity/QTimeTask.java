package com.mes.qtime.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Q-Time 监控任务（表 qtime_task）。
 * D3 决策：与状态转移同事务写本表（registered_at），投递器异步写 Redis ZSet；
 * Redis 数据丢失可依本表重建，故障不误 Hold。
 */
@Data
@TableName("qtime_task")
public class QTimeTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String lotId;
    private Long qtimeRuleId;
    private Integer waitingStepSeq;

    private LocalDateTime dueWarningAt;
    private LocalDateTime dueTimeoutAt;

    /** 状态: REGISTERED/WARNING/EXPIRED/CANCELLED/DONE */
    private String status;

    private LocalDateTime registeredAt;
    private LocalDateTime dispatchedAt;
    private LocalDateTime triggeredAt;
    private LocalDateTime cancelledAt;
}
