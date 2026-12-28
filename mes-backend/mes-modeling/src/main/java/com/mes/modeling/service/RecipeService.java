package com.mes.modeling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ErrorCode;
import com.mes.common.exception.BizException;
import com.mes.modeling.dto.RecipeCreateRequest;
import com.mes.modeling.entity.Product;
import com.mes.modeling.entity.Recipe;
import com.mes.modeling.entity.RouteStep;
import com.mes.modeling.mapper.ProductMapper;
import com.mes.modeling.mapper.RecipeMapper;
import com.mes.modeling.mapper.RouteStepMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产品配方服务（FR-01-3）：与（产品, 工序）绑定、版本化。
 * 版本一经投产即只读；修改参数须创建新版本。
 */
@Service
@RequiredArgsConstructor
public class RecipeService {

    private final RecipeMapper recipeMapper;
    private final ProductMapper productMapper;
    private final RouteStepMapper routeStepMapper;

    public Page<Recipe> page(long pageNum, long pageSize, Long productId) {
        return recipeMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<Recipe>()
                        .eq(productId != null, Recipe::getProductId, productId)
                        .orderByAsc(Recipe::getRecipeCode).orderByDesc(Recipe::getVersion));
    }

    public Recipe getById(Long id) {
        Recipe recipe = recipeMapper.selectById(id);
        if (recipe == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "配方不存在: " + id);
        }
        return recipe;
    }

    @Transactional
    public Long create(RecipeCreateRequest request) {
        int version = request.version() == null ? 1 : request.version();
        if (productMapper.selectById(request.productId()) == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "产品不存在: " + request.productId());
        }
        RouteStep step = routeStepMapper.selectById(request.routeStepId());
        if (step == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "工序不存在: " + request.routeStepId());
        }
        Long exists = recipeMapper.selectCount(new LambdaQueryWrapper<Recipe>()
                .eq(Recipe::getRecipeCode, request.recipeCode())
                .eq(Recipe::getVersion, version));
        if (exists > 0) {
            throw new BizException(ErrorCode.DUPLICATE_CODE,
                    "配方版本已存在: " + request.recipeCode() + " v" + version);
        }
        Recipe recipe = new Recipe();
        recipe.setRecipeCode(request.recipeCode());
        recipe.setRecipeName(request.recipeName());
        recipe.setVersion(version);
        recipe.setProductId(request.productId());
        recipe.setRouteStepId(request.routeStepId());
        recipe.setParamDigest(request.paramDigest());
        try {
            recipeMapper.insert(recipe);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE,
                    "同产品同工序下该配方版本已存在");
        }
        return recipe.getId();
    }

    /**
     * 仅允许修改名称与参数摘要；换产品/工序/版本 = 新建配方版本。
     */
    @Transactional
    public void updateDigest(Long id, String recipeName, String paramDigest) {
        Recipe recipe = getById(id);
        if (recipeName != null && !recipeName.isBlank()) {
            recipe.setRecipeName(recipeName);
        }
        if (paramDigest != null) {
            recipe.setParamDigest(paramDigest);
        }
        recipeMapper.updateById(recipe);
    }

    /**
     * 新版本：复制既有配方定义。
     */
    @Transactional
    public Long newVersion(Long id) {
        Recipe source = getById(id);
        Recipe copy = new Recipe();
        copy.setRecipeCode(source.getRecipeCode());
        copy.setRecipeName(source.getRecipeName());
        copy.setVersion(source.getVersion() + 1);
        copy.setProductId(source.getProductId());
        copy.setRouteStepId(source.getRouteStepId());
        copy.setParamDigest(source.getParamDigest());
        try {
            recipeMapper.insert(copy);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "目标版本已存在");
        }
        return copy.getId();
    }
}
