package com.mes.rule.core;

/**
 * 进站防呆规则接口（状态机设计 §4）。
 * 新增规则 = 新增实现类 + 注册为 Spring Bean，不修改规则链核心（NFR-07 开闭原则）。
 * 如规则量扩大到数百条，可整体切换为 Drools，本接口即切换边界。
 */
public interface TrackInRule {

    /** 执行顺序（小的先执行），与 §4 规则 1~5 对应 */
    int order();

    String name();

    RuleResult check(TrackInContext context);
}
