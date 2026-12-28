package com.mes.modeling.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 创建工艺路线（含工序序列）
 */
public record RouteCreateRequest(
        @NotBlank String routeCode,
        @NotBlank String routeName,
        Integer version,
        Long productId,
        @NotEmpty @Valid List<RouteStepDTO> steps) {
}
