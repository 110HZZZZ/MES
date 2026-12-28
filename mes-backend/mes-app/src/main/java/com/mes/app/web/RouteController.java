package com.mes.app.web;

import com.mes.common.api.ApiResponse;
import com.mes.modeling.dto.RouteCreateRequest;
import com.mes.modeling.dto.RouteStepsUpdateRequest;
import com.mes.modeling.service.RouteService;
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

import java.util.Map;

@RestController
@RequestMapping("/api/routes")
@RequiredArgsConstructor
public class RouteController {

    private final RouteService routeService;

    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) String routeCode) {
        return ApiResponse.ok(routeService.page(pageNum, pageSize, routeCode));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getById(@PathVariable Long id) {
        return ApiResponse.ok(Map.of(
                "route", routeService.getById(id),
                "steps", routeService.steps(id)));
    }

    /** 创建路线（含工序序列，step_seq 须从 1 连续递增） */
    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody RouteCreateRequest request) {
        return ApiResponse.ok(routeService.create(request));
    }

    /** 全量替换工序序列；已被 Lot 引用的版本拒绝修改 */
    @PutMapping("/{id}/steps")
    public ApiResponse<Void> updateSteps(@PathVariable Long id,
                                         @Valid @RequestBody RouteStepsUpdateRequest request) {
        routeService.updateSteps(id, request);
        return ApiResponse.ok();
    }

    /** 升版本：复制最新版本全部工序，生成 version+1 */
    @PostMapping("/{routeCode}/new-version")
    public ApiResponse<Long> newVersion(@PathVariable String routeCode) {
        return ApiResponse.ok(routeService.newVersion(routeCode));
    }
}
