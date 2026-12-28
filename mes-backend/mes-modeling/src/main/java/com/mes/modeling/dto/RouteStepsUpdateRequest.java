package com.mes.modeling.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 更新工序序列：仅未投产路线允许；body.version 须与当前版本一致
 */
public record RouteStepsUpdateRequest(
        @NotNull Integer version,
        @NotEmpty @Valid List<RouteStepDTO> steps) {
}
