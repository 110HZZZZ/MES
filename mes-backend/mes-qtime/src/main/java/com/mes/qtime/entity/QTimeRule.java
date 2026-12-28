package com.mes.qtime.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Q-Time 监控规则（表 qtime_rule）：按 路线版本 + 工序区间 配置阈值（FR-04-1）
 */
@Data
@TableName("qtime_rule")
public class QTimeRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long routeId;
    private Integer routeVersion;

    /** 起点工序（TrackOut 时） */
    private Integer fromStepSeq;
    /** 终点工序（下次 TrackIn 前） */
    private Integer toStepSeq;

    /** 预警阈值（分钟） */
    private Integer warningMinutes;
    /** 硬超时阈值（分钟，超时自动 Hold） */
    private Integer timeoutMinutes;

    private Boolean enabled;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
