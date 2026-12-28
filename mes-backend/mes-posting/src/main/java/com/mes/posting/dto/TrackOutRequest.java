package com.mes.posting.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Track-Out 请求
 */
public record TrackOutRequest(
        @NotBlank String requestId,
        @NotBlank String operator) {
}
