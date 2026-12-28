package com.mes.qtime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.qtime.entity.QTimeTask;
import com.mes.qtime.mapper.QTimeTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Q-Time 任务查询（预警看板 / 超时统计，FR-04 看板需求）。
 */
@Service
@RequiredArgsConstructor
public class QTimeTaskQueryService {

    private final QTimeTaskMapper taskMapper;

    /** 按状态/批次过滤分页；预警看板按超时到期时间升序（剩余时间最少的排最前） */
    public Page<QTimeTask> page(long pageNum, long pageSize, String lotId,
                                String status, boolean onlyWarning) {
        LambdaQueryWrapper<QTimeTask> wrapper = new LambdaQueryWrapper<QTimeTask>()
                .eq(lotId != null && !lotId.isBlank(), QTimeTask::getLotId, lotId)
                .eq(status != null && !status.isBlank(), QTimeTask::getStatus, status);
        if (onlyWarning) {
            wrapper.in(QTimeTask::getStatus, List.of("REGISTERED", "WARNING"));
        }
        wrapper.orderByAsc(QTimeTask::getDueTimeoutAt);
        return taskMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
    }
}
