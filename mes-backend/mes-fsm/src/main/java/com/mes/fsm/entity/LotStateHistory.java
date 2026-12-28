package com.mes.fsm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 批次状态流转历史（表 lot_state_history，只增不改）
 */
@Data
@TableName("lot_state_history")
public class LotStateHistory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String lotId;

    /** 事件: RELEASE/TRACK_IN/TRACK_OUT/HOLD/RELEASE_HOLD/SPLIT/MERGE */
    private String event;

    private String fromStatus;
    private String toStatus;

    private Long machineId;
    private String operator;

    /** 客户端请求幂等 ID，联合唯一键 (lot_id, request_id) 防重 */
    private String requestId;

    private Integer beforeVersion;
    private Integer afterVersion;

    private String remark;

    private LocalDateTime createdAt;
}
