package com.mes.modeling.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 工序项
 */
public record RouteStepDTO(
        @NotNull Integer stepSeq,
        @NotNull String stepCode,
        @NotNull String stepName,
        @NotNull Long machineGroupId,
        Long defaultRecipeId) {
}
