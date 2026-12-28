package com.mes.posting.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Track-In 请求
 */
public record TrackInRequest(
        @NotNull Long machineId,
        @NotBlank String requestId,
        @NotBlank String operator) {
}
