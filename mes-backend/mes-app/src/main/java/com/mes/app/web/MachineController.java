package com.mes.app.web;

import com.mes.common.api.ApiResponse;
import com.mes.modeling.dto.MachineStatusUpdateRequest;
import com.mes.modeling.entity.Machine;
import com.mes.modeling.service.MachineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/machines")
@RequiredArgsConstructor
public class MachineController {

    private final MachineService machineService;

    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) String status) {
        return ApiResponse.ok(machineService.page(pageNum, pageSize, status));
    }

    @GetMapping("/{id}")
    public ApiResponse<Machine> getById(@PathVariable Long id) {
        return ApiResponse.ok(machineService.getById(id));
    }

    @PostMapping
    public ApiResponse<Machine> create(@RequestBody Machine machine) {
        return ApiResponse.ok(machineService.create(machine));
    }

    /** 机台状态变更（RUN/IDLE/DOWN/PM），实时生效于后续 Track-In 校验 */
    @PutMapping("/{id}/status")
    public ApiResponse<Void> changeStatus(@PathVariable Long id,
                                          @Valid @RequestBody MachineStatusUpdateRequest request) {
        machineService.changeStatus(id, request.status());
        return ApiResponse.ok();
    }

    /** 容量调整：不得低于当前在机数量 */
    @PutMapping("/{id}/capacity")
    public ApiResponse<Void> updateCapacity(@PathVariable Long id,
                                            @RequestParam Integer maxQty) {
        machineService.updateCapacity(id, maxQty);
        return ApiResponse.ok();
    }

    /** 机台装载 Recipe（code#version），进站一致性比对基准 */
    @PutMapping("/{id}/recipe")
    public ApiResponse<Void> loadRecipe(@PathVariable Long id,
                                        @RequestParam Long recipeId) {
        machineService.loadRecipe(id, recipeId);
        return ApiResponse.ok();
    }
}
