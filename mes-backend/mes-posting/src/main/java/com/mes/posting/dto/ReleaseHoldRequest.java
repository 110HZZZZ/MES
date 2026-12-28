package com.mes.posting.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Release 放行请求（T7）
 */
public record ReleaseHoldRequest(
        @NotBlank String requestId,
        @NotBlank String operator) {
}
