package com.mes.posting.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建 Lot（FR-01-4）
 */
public record LotCreateRequest(
        String lotNo,
        @NotNull Long productId,
        @NotNull Long routeId,
        @NotNull @Min(1) Integer qty,
        @NotBlank String operator) {
}
