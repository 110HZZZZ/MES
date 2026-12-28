package com.mes.app.web;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ApiResponse;
import com.mes.qtime.entity.QTimeRule;
import com.mes.qtime.service.QTimeRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Q-Time 规则维护接口（FR-04-1）
 */
@RestController
@RequestMapping("/api/qtime-rules")
@RequiredArgsConstructor
public class QTimeRuleController {

    private final QTimeRuleService ruleService;

    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) Long routeId,
                               @RequestParam(required = false) Integer routeVersion) {
        Page<QTimeRule> page = ruleService.page(pageNum, pageSize, routeId, routeVersion);
        return ApiResponse.ok(page);
    }

    @GetMapping("/{id}")
    public ApiResponse<QTimeRule> getById(@PathVariable Long id) {
        return ApiResponse.ok(ruleService.getById(id));
    }

    @PostMapping
    public ApiResponse<QTimeRule> create(@Valid @RequestBody QTimeRule rule) {
        return ApiResponse.ok(ruleService.create(rule));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody QTimeRule patch) {
        ruleService.update(id, patch);
        return ApiResponse.ok();
    }

    /** 启用/停用：变更对存量 Lot 下一轮扫描生效 */
    @PutMapping("/{id}/enabled")
    public ApiResponse<Void> changeEnabled(@PathVariable Long id,
                                           @RequestParam boolean enabled) {
        ruleService.changeEnabled(id, enabled);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        ruleService.delete(id);
        return ApiResponse.ok();
    }
}
