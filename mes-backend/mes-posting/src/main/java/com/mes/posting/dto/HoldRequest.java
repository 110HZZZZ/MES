package com.mes.posting.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Hold 暂扣请求：source = MANUAL / AUTO_QTIME
 */
public record HoldRequest(
        @NotBlank String source,
        @NotBlank String reasonCode,
        String reasonDetail,
        @NotBlank String requestId,
        @NotBlank String operator) {
}
