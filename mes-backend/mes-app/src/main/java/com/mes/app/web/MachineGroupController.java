package com.mes.app.web;

import com.mes.common.api.ApiResponse;
import com.mes.modeling.dto.MachineGroupCreateRequest;
import com.mes.modeling.entity.MachineGroup;
import com.mes.modeling.service.MachineGroupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/machine-groups")
@RequiredArgsConstructor
public class MachineGroupController {

    private final MachineGroupService machineGroupService;

    /** 全量机台组列表 */
    @GetMapping
    public ApiResponse<List<MachineGroup>> list() {
        return ApiResponse.ok(machineGroupService.listAll());
    }

    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody MachineGroupCreateRequest request) {
        return ApiResponse.ok(machineGroupService.create(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getById(@PathVariable Long id) {
        return ApiResponse.ok(Map.of(
                "group", machineGroupService.getById(id),
                "memberMachineIds", machineGroupService.memberIds(id)));
    }

    @PostMapping("/{id}/items")
    public ApiResponse<Void> addItems(@PathVariable Long id, @RequestBody Map<String, java.util.List<Long>> body) {
        machineGroupService.addItems(id, body.get("machineIds"));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/items/{machineId}/remove")
    public ApiResponse<Void> removeItem(@PathVariable Long id, @PathVariable Long machineId) {
        machineGroupService.removeItem(id, machineId);
        return ApiResponse.ok();
    }
}
