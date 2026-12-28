# 迭代 4 · Q-Time 引擎闭环报告

| 项目 | 内容 |
|---|---|
| 文档编号 | RPT-MES-QTIME-001 |
| 范围 | FR-04（Q-Time 超时监控引擎全闭环）、FR-05-4（硬超时拒绝进站）、NFR-04（时效验收） |
| 验证环境 | Windows 本机：MySQL 8.0 + Redis（原生）+ Spring Boot 3.3.4，Kafka 未启动（验证降级路径） |
| 测试方法 | 集成测试 8 例（时钟模拟 + 故障注入）+ REST 实时端到端演示（`scripts/qtime-demo.ps1`） |

---

## 1. 引擎架构（决策 D3 落地）

```
Track-Out/放行（过账事务内）
  └─ registerTask：qtime_task 落库（REGISTERED，与状态转移同事务）
        │
        ▼  调度器 dispatchPending（1s 一轮）
Redis ZSet mes:qtime:delay（双刻度：{taskId}:W 预警 / {taskId}:T 硬超时）
        │
        ▼  调度器 scanDue（1s 一轮，ZSet 到期弹出）
预警刻度：CAS REGISTERED→WARNING → event_outbox(QTIME_WARNING) → Kafka qtime.warning
超时刻度：走过账引擎自动 Hold（Redis 锁+状态机+乐观锁）→ CAS 标记 EXPIRED
        │                                   └─ 失败(锁冲突/系统错误)→ 重新入队 1s 后重试
        ▼  调度器 scanFallback（10s 一轮，直查任务表）
Redis 数据丢失时的兜底通道：不漏触发、不误 Hold（D3 先落库后投递）
        │
        ▼  离开等待（Track-In / 人工 Hold）
cancelTask：取消未到期任务（FR-04-5）
```

关键设计点：

1. **先落库再投递（D3）**：任务与状态转移同事务写 `qtime_task`，Redis 丢失可依表重建（`POST /api/qtime-tasks/rebuild`），故障不误 Hold
2. **双刻度投递**：预警与硬超时独立刻度，预警精度不受超时阈值影响
3. **自动 Hold 复用过账引擎**：mes-qtime 定义端口 `QTimeAutoHoldExecutor`，装配层桥接 `PostingService.hold`（Redis 锁 + 状态机 + 乐观锁 + 历史表幂等键），与人工操作并发时结果一致（不双 Hold）；模块依赖方向无环（`ObjectProvider` 延迟解析合法业务环）
4. **触发幂等三重保障**：ZSet `remove` 抢占 + 预警 CAS（REGISTERED→WARNING）+ Hold 先行后 CAS 标记 EXPIRED
5. **预警走 Outbox（D4 复用）**：`QTIME_WARNING` 事件入 `event_outbox`，`OutboxPublisher` 按事件类型路由 `qtime.warning` topic；Kafka 不可用时留表补偿

## 2. NFR-04 时效实测（真实时钟，`scripts/qtime-demo.ps1`）

| 指标 | 阈值 | 实测 | 判定 |
|---|---|---|---|
| FR-04-3 预警触发延迟（自阈值时刻起） | ≤ 1s | **407 ms** | ✅ PASS |
| FR-04-4 自动 Hold 延迟（自硬超时时刻起） | ≤ 2s | **~1.1 s** | ✅ PASS |

实测证据链（Lot `L20261228151028456`，规则：预警 0min / 硬超时 1min）：

| qtime_task | 状态 | registered_at | due_timeout_at | triggered_at | 延迟 |
|---|---|---|---|---|---|
| id=25 | EXPIRED | 15:10:28.529 | 15:11:28.529 | 15:11:29.309 | **780 ms** |
| id=26（放行后重注册） | WARNING | 15:11:29.647 | 15:12:29.647 | 15:11:30.353 | **706 ms**（预警） |

状态历史：`HOLD WAITING→HELD by=SYSTEM req=QTIME-T25`（自动 Hold，source=AUTO_QTIME，qtime_task_id=25 回填）；`RELEASE_HOLD HELD→WAITING` 后自动重注册新 Q-Time 窗口（T7）。

## 3. 集成测试结果（8/8 全绿，时钟模拟 + 故障注入）

| 场景 | 验收点 | 结果 |
|---|---|---|
| 预警触发 | REGISTERED→WARNING + QTIME_WARNING 入 outbox，批次不 Hold | ✅ |
| 硬超时自动 Hold | AUTO_QTIME + 原因码 QTIME_TIMEOUT + qtime_task_id 回填，任务 EXPIRED | ✅ |
| 离开等待取消（FR-04-5） | Track-In 后任务 CANCELLED，兜底扫描不误 Hold，hold_record = 0 | ✅ |
| 人工/自动并发一致性（FR-04-4） | 人工先 Hold（到期任务不取消），自动 Hold 到点放弃，hold_record = 1（MANUAL） | ✅ |
| Redis 数据丢失 | ZSet 清空后 scanFallback 依表兜底自动 Hold | ✅ |
| 延迟队列重建 | `rebuild()` 重投 ZSet 后主通道恢复 | ✅ |
| 硬超时拒绝进站（FR-05-4） | 任务到期未处置时 Track-In → `B0401 QTIME_EXPIRED` | ✅ |
| 规则校验（FR-04-1） | timeout>warning、区间唯一、停用即生效 | ✅ |

全量回归：mes-fsm 15 例 + mes-rule 8 例 + mes-app 8 例 = **31/31 通过**。

## 4. 验证中发现并修复的缺陷

1. **调度线程池单线程被 Outbox 阻塞（P0）**：Kafka 未启动时 `OutboxPublisher` 发送阻塞（默认 `max.block.ms=60s`）占满唯一 `scheduling-1` 线程，Q-Time 扫描器饿死——实时演示首轮 95s 未触发即此因。修复：`spring.task.scheduling.pool.size=4` + producer `max.block.ms=3000`
2. **自动 Hold 与 cancelTask 竞争**：`doHold` 内 `cancelTask` 会把本次要标记 EXPIRED 的到期任务提前置 CANCELLED。修复：系统自动 Hold（qtimeTaskId 非空）跳过 cancelTask，任务由扫描器 CAS 标记 EXPIRED
3. **`PostingService.hold` 异常语义**：状态非法/幂等拒绝以 BizException 抛出而非失败码返回，端口实现统一捕获映射（B0105→幂等完成 / B0102→放弃不双 Hold / B0103、B0104→重试）
4. **规则配置 SQL 防线**：`QTimeRuleService` 补齐参数校验 + 区间唯一预检（与 `uk_rule`/`chk_rule_window` 数据库约束双保险）

## 5. 产物

- 引擎核心：`mes-qtime`（`QTimeServiceImpl`：dispatchPending / scanDue / scanFallback / rebuild）
- 端口与装配：`port/QTimeAutoHoldExecutor`、`port/QTimeWarningPublisher` + `mes-app/config/QTimeConfiguration`
- 调度器：`mes-app/qtime/QTimeScheduler`（1s 主扫描 + 10s 兜底，支持 `mes.qtime.scheduler.enabled` 开关）
- REST：`/api/qtime-rules`（CRUD + 启停）、`/api/qtime-tasks`（看板分页 + rebuild）
- 集成测试：`mes-app/src/test/.../QTimeEngineIntegrationTest.java`（8 例）
- 实时演示：`scripts/qtime-demo.ps1`（可重复执行，输出 NFR-04 时效实测）

## 6. 后续计划

- Kafka 环境就绪后验证 `qtime.warning` 端到端消费
- 迭代 5（可选）：预警看板前端化（SSE 推送）、JMeter 梯度压测补测 P99（NFR-02）
