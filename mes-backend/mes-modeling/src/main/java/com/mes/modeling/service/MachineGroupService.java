package com.mes.modeling.service;

import com.mes.common.api.ErrorCode;
import com.mes.common.exception.BizException;
import com.mes.modeling.dto.MachineGroupCreateRequest;
import com.mes.modeling.entity.Machine;
import com.mes.modeling.entity.MachineGroup;
import com.mes.modeling.entity.MachineGroupItem;
import com.mes.modeling.mapper.MachineGroupItemMapper;
import com.mes.modeling.mapper.MachineGroupMapper;
import com.mes.modeling.mapper.MachineMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MachineGroupService {

    private final MachineGroupMapper groupMapper;
    private final MachineGroupItemMapper itemMapper;
    private final MachineMapper machineMapper;

    @Transactional
    public Long create(MachineGroupCreateRequest request) {
        MachineGroup group = new MachineGroup();
        group.setGroupCode(request.groupCode());
        group.setGroupName(request.groupName());
        try {
            groupMapper.insert(group);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "机台组编码已存在: " + request.groupCode());
        }
        addItems(group.getId(), request.machineIds());
        return group.getId();
    }

    public MachineGroup getById(Long id) {
        MachineGroup group = groupMapper.selectById(id);
        if (group == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "机台组不存在: " + id);
        }
        return group;
    }

    /** 全量机台组列表（供前端下拉/列表页使用） */
    public List<MachineGroup> listAll() {
        return groupMapper.selectList(null);
    }

    public List<Long> memberIds(Long groupId) {
        return itemMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MachineGroupItem>()
                        .eq(MachineGroupItem::getGroupId, groupId))
                .stream().map(MachineGroupItem::getMachineId).toList();
    }

    @Transactional
    public void addItems(Long groupId, List<Long> machineIds) {
        getById(groupId);
        for (Long machineId : machineIds) {
            requireMachine(machineId);
            MachineGroupItem item = new MachineGroupItem();
            item.setGroupId(groupId);
            item.setMachineId(machineId);
            try {
                itemMapper.insert(item);
            } catch (DuplicateKeyException e) {
                throw new BizException(ErrorCode.DUPLICATE_CODE,
                        "机台已在组内: group=" + groupId + ", machine=" + machineId);
            }
        }
    }

    @Transactional
    public void removeItem(Long groupId, Long machineId) {
        itemMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MachineGroupItem>()
                .eq(MachineGroupItem::getGroupId, groupId)
                .eq(MachineGroupItem::getMachineId, machineId));
    }

    private void requireMachine(Long machineId) {
        Machine machine = machineMapper.selectById(machineId);
        if (machine == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "机台不存在: " + machineId);
        }
    }
}
