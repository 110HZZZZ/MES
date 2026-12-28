package com.mes.modeling.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机台组（表 machine_group）：Route 的 Step 通过机台组绑定可加工机台集合
 */
@Data
@TableName("machine_group")
public class MachineGroup {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String groupCode;
    private String groupName;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
