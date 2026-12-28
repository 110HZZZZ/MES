package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机台（表 machine）。容量扣减用 MachineMapper 的条件原子更新，不走字段 set。
 */
@Data
@TableName("machine")
public class Machine {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String machineCode;
    private String machineName;

    /** 状态: RUN/IDLE/DOWN/PM（SEMI E10） */
    private String status;

    private Integer maxQty;
    private Integer currentQty;

    /** 当前装载 Recipe（code#version），进站一致性比对基准 */
    private String loadedRecipeCode;

    @Version
    private Integer version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
