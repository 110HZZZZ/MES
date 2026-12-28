package com.mes.modeling.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 创建机台组（含成员机台）
 */
public record MachineGroupCreateRequest(
        @NotBlank String groupCode,
        @NotBlank String groupName,
        @NotEmpty List<Long> machineIds) {
}
