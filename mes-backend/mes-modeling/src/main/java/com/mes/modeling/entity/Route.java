package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工艺路线（表 route，版本化）：
 * 投产前可改，投产后（有 Lot 引用该 route_id + version）修改须升版本（FR-01-2）。
 */
@Data
@TableName("route")
public class Route {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String routeCode;
    private String routeName;

    private Integer version;

    private Long productId;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
