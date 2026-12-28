package com.mes.modeling.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建配方
 */
public record RecipeCreateRequest(
        @NotBlank String recipeCode,
        @NotBlank String recipeName,
        @NotNull Long productId,
        @NotNull Long routeStepId,
        Integer version,
        String paramDigest) {
}
