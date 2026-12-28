package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 产品配方（表 recipe，版本化）：与（产品, 工序）绑定（FR-01-3）
 */
@Data
@TableName("recipe")
public class Recipe {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String recipeCode;
    private String recipeName;

    private Integer version;

    private Long productId;
    private Long routeStepId;

    private String paramDigest;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
