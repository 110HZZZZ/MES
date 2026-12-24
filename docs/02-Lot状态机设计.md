# Lot 全生命周期状态机设计

| 项目 | 内容 |
|---|---|
| 文档编号 | DES-MES-FSM-001 |
| 关联文档 | 《01-SRS-需求规格说明书》FR-02 / FR-03 |
| 版本 | V1.0（草案） |

---

## 1. 状态图（Mermaid）

```mermaid
stateDiagram-v2
    [*] --> CREATED : 创建 Lot
    CREATED --> WAITING : Release 投料
    WAITING --> PROCESSING : TrackIn 进站
    PROCESSING --> WAITING : TrackOut 出站（非末道）
    PROCESSING --> DONE : TrackOut 出站（末道）
    WAITING --> HELD : Hold（手动 / Q-Time 自动）
    PROCESSING --> HELD : Hold（异常）
    HELD --> WAITING : Release 放行
    DONE --> [*]

    note right of WAITING
        Split / Merge 仅在 WAITING 态执行：
        不改变状态，仅变更数量与父子 Lot 关系
    end note

    note right of PROCESSING
        TrackIn 前置防呆校验：
        机台状态 / Recipe 一致性 / 容量 / Q-Time
    end note
```

---

## 2. 状态定义

| 状态 | 名称 | 说明 | 允许的操作 |
|---|---|---|---|
| `CREATED` | 已创建 | Lot 建档完成，尚未投料 | Release、Hold |
| `WAITING` | 待加工 | 在某 Step 队列中等待加工 | TrackIn、Split、Merge、Hold |
| `PROCESSING` | 加工中 | 已上机，正在加工 | TrackOut、Hold |
| `HELD` | 暂扣 | 冻结态，禁止一切过账 | Release（放行）、报废（扩展） |
| `DONE` | 完工 | 终态，全 Route 加工完成 | 仅查询 |

设计约束：

1. **状态编码**：使用短字符串枚举（非魔法数字），数据库存 `VARCHAR(16)` + 字典表校验。
2. **HELD 记录来源**：`hold_record` 区分 `MANUAL`（手动）与 `AUTO_QTIME`（Q-Time 自动），并保存原因码与操作人。
3. **DONE 为终态**：不可逆；报废（Scrap）作为 P2 扩展，从 `HELD/WAITING` 迁出。

---

## 3. 状态转移表（实现契约）

> 实现时此表即配置数据/代码中的转移注册表，**不在转移逻辑中写 if-else 散落判断**。

| # | 事件 | 源状态 | 目标状态 | 守卫条件（Guard） | 动作（Action） |
|---|---|---|---|---|---|
| T1 | Release | CREATED | WAITING | Route 版本有效 | 写历史；注册 Q-Time 首段监控（如规则定义） |
| T2 | TrackIn | WAITING | PROCESSING | 规则链全部通过（见 §4） | 机台容量占用 +1（原子条件更新）；记录机台/Recipe 快照；注册离开等待事件 → **取消本段 Q-Time 任务** |
| T3 | TrackOut | PROCESSING | WAITING | 存在下一 Step | 容量释放；写历史；**按 Q-Time 规则注册下一段延迟任务** |
| T4 | TrackOut | PROCESSING | DONE | 当前为末道 Step | 容量释放；写历史；取消残留 Q-Time 任务；发完工事件 |
| T5 | Hold | WAITING | HELD | 无进行中过账事务 | 写 `hold_record`（来源 MANUAL/AUTO_QTIME）；取消 Q-Time 任务 |
| T6 | Hold | PROCESSING | HELD | 允许（设备异常等场景），TrackOut 先行补偿 | 写 `hold_record`；容量释放（异常补偿路径） |
| T7 | Release | HELD | WAITING | 有对应未关闭的 Hold 记录 | 关闭 `hold_record`；重新注册 Q-Time 任务（剩余窗口） |
| T8 | Split | WAITING | WAITING（子 Lot） | 数量 ≥ 2；子 Lot 数量合计 = 原数量 | 原 Lot 置 `SPLIT` 结束标记；生成子 Lot 并继承 Route/历史链 |
| T9 | Merge | WAITING ×N | WAITING（合并 Lot） | 同产品、同 Route 版本、同 Step | 生成合并 Lot；保留全部来源历史链 |

**说明**：

- T8/T9 是「同态内操作」，不产生状态迁移，但必须写历史（事件类型为 SPLIT/MERGE）。
- Q-Time 任务的注册/取消与状态转移**同事务落库、异步投递**：先写 `qtime_task` 表（与转移同事务），再由独立投递器写 Redis/Kafka，保证故障可补偿重建（对齐 SRS FR-04-2）。

---

## 4. TrackIn 守卫条件（防呆规则链）

执行顺序（短路式，任一失败即拒绝并返回首个失败原因）：

```
状态前置校验 → 机台状态校验 → Recipe 一致性比对 → 容量校验 → Q-Time 校验
```

| 序 | 规则 | 失败错误码 | 说明 |
|---|---|---|---|
| 1 | Lot 状态 = WAITING 且前置 Step 完成 | `LOT_STATE_INVALID` | 状态机表已拦截，此处双保险 |
| 2 | 机台状态 ∈ {Run, Idle} | `MACHINE_NOT_AVAILABLE` | Down/PM 拒绝 |
| 3 | 机台装载 Recipe == Lot 当前 Step 绑定 Recipe（版本级） | `RECIPE_MISMATCH` | 核心防呆项 |
| 4 | 机台 current_qty < max_qty | `MACHINE_CAPACITY_FULL` | 以原子条件更新最终裁决 |
| 5 | Lot 无未关闭 Q-Time 硬超时 | `QTIME_EXPIRED` | 须先走超时处置 |

规则实现为 `TrackInRule` 接口策略链（自研，预留 Drools 切换点），满足 SRS NFR-07 开闭原则。

---

## 5. 并发控制与状态机的协作（核心）

同一 Lot 的并发过账采用「**Redis 分布式锁（串行化入口）+ 数据库乐观锁（最终防线）**」双层防护：

```
请求 → 获取 Redis 锁 lock:lot:{lotId}（等待上限可配置）
     ├─ 失败 → 409 CONFLICT（可重试语义）
     └─ 成功 → 开启 DB 事务
                → 读取 Lot（带 version）
                → 守卫校验（规则链）
                → UPDATE lot SET status=..., version=version+1 WHERE id=? AND version=?（乐观锁）
                → 容量原子更新 / 历史写入
                → 提交事务
                → 发布 Kafka 事件（事务提交后）
                → 释放 Redis 锁
```

**关键规则**：

1. **锁顺序**：先 Redis 锁、后 DB 事务；释放顺序相反（事务提交后再释放锁），否则另一请求可能读到未提交状态。
2. **乐观锁兜底**：即使 Redis 锁因过期被意外穿透，`WHERE version=?` 保证更新串行化，冲突方重试（上限可配置）后失败返回 409。
3. **容量防线**：机台容量用 `UPDATE machine SET current_qty = current_qty + 1 WHERE id=? AND current_qty < max_qty`，影响行数为 0 即容量已满（对齐 SRS NFR-03）。
4. **幂等**：Track-In 请求携带客户端 `requestId`，历史表唯一键 `(lot_id, request_id)` 防重。
5. **自动 Hold 与人工操作并发**：Hold 动作同样走锁 + 乐观锁路径，天然互斥，不会双 Hold（对齐 SRS FR-04-4）。

---

## 6. 数据留痕

- `lot_state_history`：`id, lot_id, event, from_status, to_status, machine_id, operator, request_id, before_version, after_version, remark, created_at`
- 历史表只增不改；按 `(lot_id, created_at)` 建索引支持轨迹重放
- 任意 Lot 可依历史完整重放状态机轨迹（对齐 SRS FR-02-2、NFR-06）

---

## 7. 实现建议

- 状态机引擎：自研「转移表驱动」状态机（转移表即 §3 契约），或采用 Spring StateMachine；**禁止在业务代码中散落状态 if-else**
- 转移入口统一为 `LotStateMachine.fire(lotId, event, context)`，返回 `TransitionResult`
- 单元测试以 §3 转移表为用例矩阵：合法转移逐条验证 + 全部非法组合（状态 × 事件）验证拒绝
