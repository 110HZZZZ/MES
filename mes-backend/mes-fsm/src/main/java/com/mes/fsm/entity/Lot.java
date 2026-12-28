package com.mes.fsm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 晶圆批次（表 lot）
 */
@Data
@TableName("lot")
public class Lot {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 批次业务编号，全局唯一 */
    private String lotId;

    private Long productId;

    /** 创建时锁定的路线及其版本 */
    private Long routeId;
    private Integer routeVersion;

    /** 当前/待加工工序序号 */
    private Integer currentStepSeq;

    private Integer qty;

    /** 状态: CREATED/WAITING/PROCESSING/HELD/DONE */
    private String status;

    /** 在机机台 ID（PROCESSING 态非空） */
    private Long currentMachineId;

    /** 父批次（Split 子批次指向原批次） */
    private String parentLotId;

    /** 乐观锁版本号（NFR-01 最终防线） */
    @Version
    private Integer version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
