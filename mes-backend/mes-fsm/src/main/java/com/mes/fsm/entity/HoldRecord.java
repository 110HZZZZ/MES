package com.mes.fsm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 暂扣记录（表 hold_record）：放行即闭合，不删行
 */
@Data
@TableName("hold_record")
public class HoldRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String lotId;

    /** 来源: MANUAL / AUTO_QTIME */
    private String source;

    private String reasonCode;
    private String reasonDetail;

    /** 关联 Q-Time 任务（自动 Hold 时回填） */
    private Long qtimeTaskId;

    private String operator;

    private LocalDateTime openedAt;
    private LocalDateTime closedAt;
    private String closeOperator;
}
