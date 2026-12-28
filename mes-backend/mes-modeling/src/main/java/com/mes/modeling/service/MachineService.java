package com.mes.modeling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ErrorCode;
import com.mes.common.enums.MachineStatus;
import com.mes.common.exception.BizException;
import com.mes.modeling.entity.Machine;
import com.mes.modeling.entity.Recipe;
import com.mes.modeling.mapper.MachineMapper;
import com.mes.modeling.mapper.RecipeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MachineService {

    private final MachineMapper machineMapper;
    private final RecipeMapper recipeMapper;

    /**
     * 机台装载 Recipe（code#version）：进站一致性比对基准（FR-05-2）。
     */
    @Transactional
    public void loadRecipe(Long id, Long recipeId) {
        Recipe recipe = recipeMapper.selectById(recipeId);
        if (recipe == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "配方不存在: " + recipeId);
        }
        Machine machine = getById(id);
        machine.setLoadedRecipeCode(recipe.getRecipeCode() + "#" + recipe.getVersion());
        if (machineMapper.updateById(machine) == 0) {
            throw new BizException(ErrorCode.CONCURRENT_CONFLICT);
        }
    }

    public Page<Machine> page(long pageNum, long pageSize, String status) {
        LambdaQueryWrapper<Machine> wrapper = new LambdaQueryWrapper<Machine>()
                .eq(status != null && !status.isBlank(), Machine::getStatus, status)
                .orderByAsc(Machine::getId);
        return machineMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
    }

    public Machine getById(Long id) {
        Machine machine = machineMapper.selectById(id);
        if (machine == null) {
            throw new BizException(ErrorCode.MACHINE_NOT_FOUND);
        }
        return machine;
    }

    @Transactional
    public Machine create(Machine machine) {
        machine.setId(null);
        if (machine.getStatus() == null) {
            machine.setStatus(MachineStatus.IDLE.name());
        }
        parseStatus(machine.getStatus());
        if (machine.getCurrentQty() == null) {
            machine.setCurrentQty(0);
        }
        if (machine.getVersion() == null) {
            machine.setVersion(0);
        }
        if (machine.getMaxQty() == null || machine.getMaxQty() < 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "容量上限必须 ≥ 1");
        }
        try {
            machineMapper.insert(machine);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "机台编码已存在: " + machine.getMachineCode());
        }
        return machine;
    }

    /**
     * 修改容量：不得低于当前在机数量
     */
    @Transactional
    public void updateCapacity(Long id, Integer maxQty) {
        if (maxQty == null || maxQty < 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "容量上限必须 ≥ 1");
        }
        Machine machine = getById(id);
        if (maxQty < machine.getCurrentQty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "容量上限不得低于当前在机数量 " + machine.getCurrentQty());
        }
        machine.setMaxQty(maxQty);
        if (machineMapper.updateById(machine) == 0) {
            throw new BizException(ErrorCode.CONCURRENT_CONFLICT);
        }
    }

    /**
     * 机台状态变更（SEMI E10）：状态变更实时生效于后续 Track-In 校验（FR-01-1）。
     * 走乐观锁更新，并发修改时冲突方报 CONCURRENT_CONFLICT。
     */
    @Transactional
    public void changeStatus(Long id, String status) {
        MachineStatus target = parseStatus(status);
        Machine machine = getById(id);
        machine.setStatus(target.name());
        if (machineMapper.updateById(machine) == 0) {
            throw new BizException(ErrorCode.CONCURRENT_CONFLICT);
        }
    }

    private MachineStatus parseStatus(String status) {
        try {
            return MachineStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "非法机台状态: " + status);
        }
    }
}
