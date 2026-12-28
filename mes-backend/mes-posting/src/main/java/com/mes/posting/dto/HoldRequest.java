package com.mes.posting.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Hold 暂扣请求：source = MANUAL / AUTO_QTIME。
 * qtimeTaskId 仅系统自动 Hold（AUTO_QTIME）回填，人工请求传 null。
 */
public record HoldRequest(
        @NotBlank String source,
        @NotBlank String reasonCode,
        String reasonDetail,
        @NotBlank String requestId,
        @NotBlank String operator,
        Long qtimeTaskId) {
}
