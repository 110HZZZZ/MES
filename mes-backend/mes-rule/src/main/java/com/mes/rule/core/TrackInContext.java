package com.mes.rule.core;

import com.mes.common.enums.MachineStatus;
import lombok.Builder;
import lombok.Data;

/**
 * 进站校验上下文：由过账引擎在规则链执行前组装（纯数据，规则实现不依赖持久层）。
 */
@Data
@Builder(toBuilder = true)
public class TrackInContext {

    private String lotId;
    private String lotStatus;
    private Integer currentStepSeq;
    private Boolean prevStepCompleted;

    private Long machineId;
    private MachineStatus machineStatus;
    private Integer machineMaxQty;
    private Integer machineCurrentQty;

    /** Lot 当前工序绑定的 Recipe 版本 */
    private String expectedRecipe;
    /** 机台当前装载的 Recipe 版本 */
    private String loadedRecipe;

    /** 是否存在未关闭的 Q-Time 硬超时 */
    private Boolean qtimeExpired;
}
