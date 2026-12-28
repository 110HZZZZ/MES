package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 机台组成员（表 machine_group_item）
 */
@Data
@TableName("machine_group_item")
public class MachineGroupItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;
    private Long machineId;
}
