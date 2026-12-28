package com.mes.fsm.core;

import com.mes.common.enums.LotStatus;

/**
 * 转移候选：(源状态, 事件) 相同时按注册顺序评估守卫，首个通过者生效。
 */
public record TransitionCandidate(LotStatus target, String guardName, String description) {
}
