package com.mes.fsm.core;

import com.mes.common.enums.LotEvent;

/**
 * 状态机统一入口（状态机设计 §7）：
 * 只做转移合法性判定，持久化由过账引擎（mes-posting）在事务内完成。
 */
public interface LotStateMachine {

    /**
     * 评估 (当前状态, 事件) 是否为合法转移，并解析出目标状态。
     *
     * @param lotId  批次编号
     * @param status 当前状态
     * @param event  触发事件
     * @param snapshot 守卫评估所需的只读快照
     */
    TransitionResult fire(String lotId, String status, LotEvent event, TransitionGuard.LotSnapshot snapshot);
}
