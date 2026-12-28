package com.mes.app.web;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ApiResponse;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.entity.LotStateHistory;
import com.mes.fsm.mapper.LotMapper;
import com.mes.fsm.mapper.LotStateHistoryMapper;
import com.mes.posting.dto.HoldRequest;
import com.mes.posting.dto.LotCreateRequest;
import com.mes.posting.dto.ReleaseHoldRequest;
import com.mes.posting.dto.TrackInRequest;
import com.mes.posting.dto.TrackOutRequest;
import com.mes.posting.service.LotService;
import com.mes.posting.service.PostingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/lots")
@RequiredArgsConstructor
public class LotController {

    private final LotService lotService;
    private final PostingService postingService;
    private final LotMapper lotMapper;
    private final LotStateHistoryMapper historyMapper;

    /** Lot 分页查询（可选状态过滤），供前端列表页使用 */
    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) String status) {
        Page<Lot> page = lotMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<Lot>()
                        .eq(status != null && !status.isBlank(), Lot::getStatus, status)
                        .orderByDesc(Lot::getId));
        return ApiResponse.ok(page);
    }

    /** 创建 Lot（FR-01-4） */
    @PostMapping
    public ApiResponse<String> create(@Valid @RequestBody LotCreateRequest request) {
        return ApiResponse.ok(lotService.createLot(request));
    }

    /** Release 投料（T1）：CREATED → WAITING */
    @PostMapping("/{lotId}/release")
    public ApiResponse<Void> release(@PathVariable String lotId,
                                     @Valid @RequestBody ReleaseHoldRequest request) {
        return lotService.release(lotId, request.requestId(), request.operator());
    }

    /** Track-In 进站（T2）：状态机 → 防呆规则链 → 容量原子占用 → 乐观锁转移 */
    @PostMapping("/{lotId}/track-in")
    public ApiResponse<Void> trackIn(@PathVariable String lotId,
                                     @Valid @RequestBody TrackInRequest request) {
        return postingService.trackIn(lotId, request.machineId(), request.requestId(), request.operator());
    }

    /** Track-Out 出站（T3/T4）：非末道回 WAITING 并注册 Q-Time，末道置 DONE */
    @PostMapping("/{lotId}/track-out")
    public ApiResponse<Void> trackOut(@PathVariable String lotId,
                                      @Valid @RequestBody TrackOutRequest request) {
        return postingService.trackOut(lotId, request.requestId(), request.operator());
    }

    /** Hold 暂扣（T5/T6）：手动 / Q-Time 自动 */
    @PostMapping("/{lotId}/hold")
    public ApiResponse<Void> hold(@PathVariable String lotId,
                                  @Valid @RequestBody HoldRequest request) {
        return postingService.hold(lotId, request);
    }

    /** Release 放行（T7）：HELD → WAITING */
    @PostMapping("/{lotId}/release-hold")
    public ApiResponse<Void> releaseHold(@PathVariable String lotId,
                                         @Valid @RequestBody ReleaseHoldRequest request) {
        return postingService.releaseHold(lotId, request.requestId(), request.operator());
    }

    /** Lot 详情 + 状态流转轨迹（FR-02-2 / FR-06） */
    @GetMapping("/{lotId}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String lotId) {
        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        if (lot == null) {
            return ApiResponse.fail(com.mes.common.api.ErrorCode.LOT_NOT_FOUND);
        }
        return ApiResponse.ok(Map.of(
                "lot", lot,
                "history", historyMapper.selectList(new LambdaQueryWrapper<LotStateHistory>()
                        .eq(LotStateHistory::getLotId, lotId)
                        .orderByAsc(LotStateHistory::getCreatedAt))));
    }
}
