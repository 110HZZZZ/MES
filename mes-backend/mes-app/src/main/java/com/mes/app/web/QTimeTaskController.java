package com.mes.app.web;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ApiResponse;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.service.QTimeService;
import com.mes.qtime.service.QTimeTaskQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Q-Time 任务查询与运维接口（预警看板 / 故障恢复）
 */
@RestController
@RequestMapping("/api/qtime-tasks")
@RequiredArgsConstructor
public class QTimeTaskController {

    private final QTimeTaskQueryService taskQueryService;
    private final QTimeService qTimeService;

    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) String lotId,
                               @RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "false") boolean onlyWarning) {
        Page<QTimeTask> page = taskQueryService.page(pageNum, pageSize, lotId, status, onlyWarning);
        return ApiResponse.ok(page);
    }

    /** Redis 延迟队列重建（D3 故障恢复：依 qtime_task 表重投 ZSet） */
    @PostMapping("/rebuild")
    public ApiResponse<Integer> rebuild() {
        return ApiResponse.ok(qTimeService.rebuild());
    }
}
