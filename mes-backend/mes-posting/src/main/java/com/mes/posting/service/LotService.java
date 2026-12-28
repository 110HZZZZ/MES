package com.mes.posting.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mes.common.api.ApiResponse;
import com.mes.common.api.ErrorCode;
import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;
import com.mes.common.exception.BizException;
import com.mes.fsm.core.LotStateMachine;
import com.mes.fsm.core.TransitionGuard;
import com.mes.fsm.core.TransitionResult;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.entity.LotStateHistory;
import com.mes.fsm.mapper.LotMapper;
import com.mes.fsm.mapper.LotStateHistoryMapper;
import com.mes.modeling.entity.Product;
import com.mes.modeling.entity.Route;
import com.mes.modeling.entity.RouteStep;
import com.mes.modeling.mapper.ProductMapper;
import com.mes.modeling.mapper.RouteMapper;
import com.mes.modeling.mapper.RouteStepMapper;
import com.mes.posting.dto.LotCreateRequest;
import com.mes.posting.lock.LotLockExecutor;
import com.mes.posting.outbox.entity.EventOutbox;
import com.mes.posting.outbox.mapper.EventOutboxMapper;
import com.mes.qtime.service.QTimeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lot 生命周期入口（FR-01-4 / T1）：创建、投料 Release。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LotService {

    private final LotLockExecutor lotLockExecutor;
    private final TransactionTemplate transactionTemplate;
    private final LotMapper lotMapper;
    private final LotStateHistoryMapper historyMapper;
    private final ProductMapper productMapper;
    private final RouteMapper routeMapper;
    private final RouteStepMapper routeStepMapper;
    private final EventOutboxMapper outboxMapper;
    private final LotStateMachine lotStateMachine;
    private final QTimeService qTimeService;

    /**
     * 创建 Lot：校验产品/路线匹配、路线含工序，生成唯一 lotId，进入 CREATED。
     */
    @Transactional
    public String createLot(LotCreateRequest request) {
        Product product = productMapper.selectById(request.productId());
        if (product == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "产品不存在: " + request.productId());
        }
        Route route = routeMapper.selectById(request.routeId());
        if (route == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "工艺路线不存在: " + request.routeId());
        }
        if (route.getProductId() != null && !route.getProductId().equals(request.productId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "产品与工艺路线不匹配");
        }
        Long stepCount = routeStepMapper.selectCount(new LambdaQueryWrapper<RouteStep>()
                .eq(RouteStep::getRouteId, route.getId()));
        if (stepCount == 0) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "路线无工序定义");
        }

        String lotId = resolveLotId(request.lotNo());
        Lot lot = new Lot();
        lot.setLotId(lotId);
        lot.setProductId(request.productId());
        lot.setRouteId(route.getId());
        lot.setRouteVersion(route.getVersion());
        lot.setCurrentStepSeq(1);
        lot.setQty(request.qty());
        lot.setStatus(LotStatus.CREATED.name());
        lot.setVersion(0);
        try {
            lotMapper.insert(lot);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "批次编号已存在: " + lotId);
        }
        insertHistory(lot, LotEvent.RELEASE, LotStatus.CREATED, request.operator(), "CREATE");
        return lotId;
    }

    /**
     * Release 投料（T1）：CREATED → WAITING，进入首工序队列并注册 Q-Time 首段监控。
     */
    public ApiResponse<Void> release(String lotId, String requestId, String operator) {
        return lotLockExecutor.executeWithLotLock(lotId, () -> transactionTemplate.execute(tx -> {
            doRelease(lotId, requestId, operator);
            return ApiResponse.ok();
        }));
    }

    private void doRelease(String lotId, String requestId, String operator) {
        Lot lot = requireLot(lotId);
        requireIdempotent(lotId, requestId);
        int stepCount = routeStepCount(lot);

        TransitionResult result = lotStateMachine.fire(lotId, lot.getStatus(), LotEvent.RELEASE,
                new TransitionGuard.LotSnapshot(lotId, lot.getStatus(),
                        lot.getCurrentStepSeq(), lot.getRouteVersion(), stepCount));
        if (!result.allowed()) {
            throw new BizException(ErrorCode.LOT_STATE_INVALID, result.message());
        }
        if (lotMapper.casUpdateStatus(lotId, result.toStatus().name(),
                lot.getCurrentStepSeq(), null, lot.getVersion()) == 0) {
            throw new BizException(ErrorCode.LOT_VERSION_CONFLICT);
        }
        insertHistory(lot, LotEvent.RELEASE, result.toStatus(), operator, requestId);
        qTimeService.registerTask(lotId, lot.getRouteId(), lot.getRouteVersion(),
                lot.getCurrentStepSeq(), LocalDateTime.now());
        insertOutbox(lot, LotEvent.RELEASE, result.toStatus());
    }

    private String resolveLotId(String lotNo) {
        if (lotNo != null && !lotNo.isBlank()) {
            return lotNo.trim();
        }
        String stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                .format(LocalDateTime.now());
        return "L" + stamp + ThreadLocalRandom.current().nextInt(100, 1000);
    }

    private Lot requireLot(String lotId) {
        Lot lot = lotMapper.selectOne(new LambdaQueryWrapper<Lot>().eq(Lot::getLotId, lotId));
        if (lot == null) {
            throw new BizException(ErrorCode.LOT_NOT_FOUND);
        }
        return lot;
    }

    private void requireIdempotent(String lotId, String requestId) {
        Long count = historyMapper.selectCount(new LambdaQueryWrapper<LotStateHistory>()
                .eq(LotStateHistory::getLotId, lotId)
                .eq(LotStateHistory::getRequestId, requestId));
        if (count > 0) {
            throw new BizException(ErrorCode.IDEMPOTENT_REJECT);
        }
    }

    private int routeStepCount(Lot lot) {
        Long count = routeStepMapper.selectCount(new LambdaQueryWrapper<RouteStep>()
                .eq(RouteStep::getRouteId, lot.getRouteId()));
        return count == null ? 0 : count.intValue();
    }

    private void insertHistory(Lot lot, LotEvent event, LotStatus toStatus,
                               String operator, String requestId) {
        LotStateHistory history = new LotStateHistory();
        history.setLotId(lot.getLotId());
        history.setEvent(event == LotEvent.RELEASE && LotStatus.CREATED.name().equals(lot.getStatus())
                ? "CREATE" : event.name());
        history.setFromStatus(lot.getStatus());
        history.setToStatus(toStatus.name());
        history.setOperator(operator == null ? "SYSTEM" : operator);
        history.setRequestId(requestId);
        history.setBeforeVersion(lot.getVersion());
        history.setAfterVersion(lot.getVersion() + 1);
        historyMapper.insert(history);
    }

    private void insertOutbox(Lot lot, LotEvent event, LotStatus toStatus) {
        EventOutbox outbox = new EventOutbox();
        outbox.setEventType("LOT_STATUS_CHANGED");
        outbox.setAggregateId(lot.getLotId());
        outbox.setPayload("{\"lotId\":\"" + lot.getLotId()
                + "\",\"event\":\"" + event.name()
                + "\",\"toStatus\":\"" + toStatus.name()
                + "\",\"qty\":" + lot.getQty() + "}");
        outbox.setStatus("PENDING");
        outbox.setRetryCount(0);
        outboxMapper.insert(outbox);
    }
}
