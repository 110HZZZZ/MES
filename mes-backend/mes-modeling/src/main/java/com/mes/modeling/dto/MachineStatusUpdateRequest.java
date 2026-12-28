package com.mes.modeling.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 机台状态变更（SEMI E10: RUN/IDLE/DOWN/PM）
 */
public record MachineStatusUpdateRequest(@NotBlank String status) {
}
