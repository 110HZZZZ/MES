package com.mes.modeling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ErrorCode;
import com.mes.common.exception.BizException;
import com.mes.modeling.dto.RouteCreateRequest;
import com.mes.modeling.dto.RouteStepDTO;
import com.mes.modeling.dto.RouteStepsUpdateRequest;
import com.mes.modeling.entity.Recipe;
import com.mes.modeling.entity.Route;
import com.mes.modeling.entity.RouteStep;
import com.mes.modeling.mapper.MachineGroupMapper;
import com.mes.modeling.mapper.RecipeMapper;
import com.mes.modeling.mapper.RouteMapper;
import com.mes.modeling.mapper.RouteStepMapper;
import com.mes.modeling.reference.RouteReferenceChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * 工艺路线服务（FR-01-2）。
 * 版本化规则：
 *   1. 创建时 (route_code, version) 唯一，version 缺省 1
 *   2. 修改 steps 前检查 RouteReferenceChecker：已被 Lot 引用的版本只读，须升版本
 *   3. newVersion 复制最新版本全部工序，生成 version+1 的新路线
 */
@Service
@RequiredArgsConstructor
public class RouteService {

    private final RouteMapper routeMapper;
    private final RouteStepMapper routeStepMapper;
    private final MachineGroupMapper machineGroupMapper;
    private final RecipeMapper recipeMapper;
    private final RouteReferenceChecker referenceChecker;

    public Page<Route> page(long pageNum, long pageSize, String routeCode) {
        return routeMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<Route>()
                        .eq(routeCode != null && !routeCode.isBlank(), Route::getRouteCode, routeCode)
                        .orderByAsc(Route::getRouteCode).orderByDesc(Route::getVersion));
    }

    public Route getById(Long id) {
        Route route = routeMapper.selectById(id);
        if (route == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "工艺路线不存在: " + id);
        }
        return route;
    }

    public List<RouteStep> steps(Long routeId) {
        return routeStepMapper.selectList(new LambdaQueryWrapper<RouteStep>()
                .eq(RouteStep::getRouteId, routeId)
                .orderByAsc(RouteStep::getStepSeq));
    }

    @Transactional
    public Long create(RouteCreateRequest request) {
        int version = request.version() == null ? 1 : request.version();
        Long exists = routeMapper.selectCount(new LambdaQueryWrapper<Route>()
                .eq(Route::getRouteCode, request.routeCode())
                .eq(Route::getVersion, version));
        if (exists > 0) {
            throw new BizException(ErrorCode.DUPLICATE_CODE,
                    "路线版本已存在: " + request.routeCode() + " v" + version);
        }
        Route route = new Route();
        route.setRouteCode(request.routeCode());
        route.setRouteName(request.routeName());
        route.setVersion(version);
        route.setProductId(request.productId());
        try {
            routeMapper.insert(route);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "路线版本已存在");
        }
        insertSteps(route.getId(), request.steps());
        return route.getId();
    }

    /**
     * 全量替换工序序列。已被 Lot 引用的版本禁止修改（FR-01-2 验收标准）。
     */
    @Transactional
    public void updateSteps(Long routeId, RouteStepsUpdateRequest request) {
        Route route = getById(routeId);
        if (!route.getVersion().equals(request.version())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "版本不一致: 当前 v" + route.getVersion() + "，请求 v" + request.version());
        }
        if (referenceChecker.isReferencedByLot(routeId, route.getVersion())) {
            throw new BizException(ErrorCode.ROUTE_IN_USE);
        }
        routeStepMapper.delete(new LambdaQueryWrapper<RouteStep>().eq(RouteStep::getRouteId, routeId));
        insertSteps(routeId, request.steps());
    }

    /**
     * 升版本：复制最新版本的全部工序生成新版本，历史 Lot 继续锁定旧版本。
     */
    @Transactional
    public Long newVersion(String routeCode) {
        List<Route> versions = routeMapper.selectList(new LambdaQueryWrapper<Route>()
                .eq(Route::getRouteCode, routeCode)
                .orderByDesc(Route::getVersion));
        if (versions.isEmpty()) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "工艺路线不存在: " + routeCode);
        }
        Route latest = versions.get(0);
        Route copy = new Route();
        copy.setRouteCode(latest.getRouteCode());
        copy.setRouteName(latest.getRouteName());
        copy.setVersion(latest.getVersion() + 1);
        copy.setProductId(latest.getProductId());
        try {
            routeMapper.insert(copy);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "目标版本已存在");
        }
        List<RouteStepDTO> stepDTOs = steps(latest.getId()).stream()
                .map(s -> new RouteStepDTO(s.getStepSeq(), s.getStepCode(), s.getStepName(),
                        s.getMachineGroupId(), s.getDefaultRecipeId()))
                .toList();
        insertSteps(copy.getId(), stepDTOs);
        return copy.getId();
    }

    /**
     * 工序序列约束：step_seq 从 1 连续递增；机台组、默认配方必须存在。
     */
    private void insertSteps(Long routeId, List<RouteStepDTO> stepDTOs) {
        List<RouteStepDTO> sorted = stepDTOs.stream()
                .sorted(Comparator.comparingInt(RouteStepDTO::stepSeq))
                .toList();
        for (int i = 0; i < sorted.size(); i++) {
            RouteStepDTO dto = sorted.get(i);
            if (dto.stepSeq() != i + 1) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "工序序号必须从 1 连续递增，期望 " + (i + 1) + "，实际 " + dto.stepSeq());
            }
            if (machineGroupMapper.selectById(dto.machineGroupId()) == null) {
                throw new BizException(ErrorCode.DATA_NOT_FOUND, "机台组不存在: " + dto.machineGroupId());
            }
            if (dto.defaultRecipeId() != null) {
                Recipe recipe = recipeMapper.selectById(dto.defaultRecipeId());
                if (recipe == null) {
                    throw new BizException(ErrorCode.DATA_NOT_FOUND, "默认配方不存在: " + dto.defaultRecipeId());
                }
            }
            RouteStep step = new RouteStep();
            step.setRouteId(routeId);
            step.setStepSeq(dto.stepSeq());
            step.setStepCode(dto.stepCode());
            step.setStepName(dto.stepName());
            step.setMachineGroupId(dto.machineGroupId());
            step.setDefaultRecipeId(dto.defaultRecipeId());
            routeStepMapper.insert(step);
        }
    }
}
