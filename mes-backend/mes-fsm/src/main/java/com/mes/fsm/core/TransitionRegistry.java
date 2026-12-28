package com.mes.fsm.core;

import com.mes.common.enums.LotEvent;
import com.mes.common.enums.LotStatus;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.mes.common.enums.LotEvent.HOLD;
import static com.mes.common.enums.LotEvent.MERGE;
import static com.mes.common.enums.LotEvent.RELEASE;
import static com.mes.common.enums.LotEvent.RELEASE_HOLD;
import static com.mes.common.enums.LotEvent.SPLIT;
import static com.mes.common.enums.LotEvent.TRACK_IN;
import static com.mes.common.enums.LotEvent.TRACK_OUT;
import static com.mes.common.enums.LotStatus.CREATED;
import static com.mes.common.enums.LotStatus.DONE;
import static com.mes.common.enums.LotStatus.HELD;
import static com.mes.common.enums.LotStatus.PROCESSING;
import static com.mes.common.enums.LotStatus.WAITING;

/**
 * 状态转移注册表 = 状态机设计 §3 转移表（T1~T9）的代码化。
 * 实现约束：新增/修改转移只改本表，不修改流转核心代码（NFR-07 开闭原则）。
 */
public final class TransitionRegistry {

    public static final String GUARD_HAS_NEXT_STEP = "HAS_NEXT_STEP";
    public static final String GUARD_IS_LAST_STEP = "IS_LAST_STEP";

    private static final Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> TABLE = build();

    private TransitionRegistry() {
    }

    private static Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> build() {
        Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> table = new EnumMap<>(LotStatus.class);

        // T1: CREATED --Release--> WAITING
        register(table, CREATED, RELEASE, List.of(
                new TransitionCandidate(WAITING, null, "投料，进入首工序队列")));

        // T2: WAITING --TrackIn--> PROCESSING（守卫条件由防呆规则链负责，见 mes-rule）
        register(table, WAITING, TRACK_IN, List.of(
                new TransitionCandidate(PROCESSING, null, "进站")));

        // T3/T4: PROCESSING --TrackOut--> WAITING / DONE，由守卫分流
        register(table, PROCESSING, TRACK_OUT, List.of(
                new TransitionCandidate(WAITING, GUARD_HAS_NEXT_STEP, "出站，进入下一工序队列"),
                new TransitionCandidate(DONE, GUARD_IS_LAST_STEP, "末道出站，完工")));

        // T5/T6: WAITING/PROCESSING --Hold--> HELD
        register(table, WAITING, HOLD, List.of(
                new TransitionCandidate(HELD, null, "手动 / Q-Time 自动暂扣")));
        register(table, PROCESSING, HOLD, List.of(
                new TransitionCandidate(HELD, null, "异常暂扣（TrackOut 由补偿路径处理）")));

        // T7: HELD --ReleaseHold--> WAITING
        register(table, HELD, RELEASE_HOLD, List.of(
                new TransitionCandidate(WAITING, null, "放行，回到等待队列")));

        // T8/T9: 同态事件，不产生状态迁移，但必须写历史
        register(table, WAITING, SPLIT, List.of(
                new TransitionCandidate(WAITING, null, "分批")));
        register(table, WAITING, MERGE, List.of(
                new TransitionCandidate(WAITING, null, "合批")));

        return copyOf(table);
    }

    private static void register(Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> table,
                                 LotStatus source, LotEvent event, List<TransitionCandidate> candidates) {
        table.computeIfAbsent(source, k -> new EnumMap<>(LotEvent.class)).put(event, candidates);
    }

    /** 查询 (源状态, 事件) 的全部候选目标，无注册即非法转移 */
    public static List<TransitionCandidate> candidates(LotStatus source, LotEvent event) {
        return TABLE.getOrDefault(source, Map.of()).getOrDefault(event, List.of());
    }

    private static Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> copyOf(
            Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> table) {
        Map<LotStatus, Map<LotEvent, List<TransitionCandidate>>> copy = new EnumMap<>(LotStatus.class);
        table.forEach((s, m) -> copy.put(s, Map.copyOf(m)));
        return Map.copyOf(copy);
    }
}
