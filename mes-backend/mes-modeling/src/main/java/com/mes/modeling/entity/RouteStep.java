package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工艺路线工序（表 route_step），step_seq 从 1 连续递增
 */
@Data
@TableName("route_step")
public class RouteStep {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long routeId;
    private Integer stepSeq;
    private String stepCode;
    private String stepName;

    private Long machineGroupId;
    private Long defaultRecipeId;

    private LocalDateTime createdAt;
}
