-- ============================================================================
-- 高并发半导体晶圆制造 MES 核心流转引擎 — MySQL 8.0 建表脚本
-- 文档编号 : DES-MES-DB-001
-- 对应文档 : 《01-SRS-需求规格说明书》§5 、《02-Lot状态机设计》§2/§3/§6
-- 全局约定 :
--   1. 引擎 InnoDB，字符集 utf8mb4；推荐会话隔离级别 READ-COMMITTED（RC），
--      减少间隙锁死锁，配合乐观锁保证过账正确性
--   2. 业务时间统一 DATETIME(3)（毫秒精度）
--   3. lot / machine 携带 version 字段做乐观锁（NFR-01 最终防线）
--   4. 状态/来源枚举存 VARCHAR(16)，应用层用枚举类约束，便于扩展
--   5. 历史类表（lot_state_history / hold_record / qtime_task）只增不改或仅闭合更新
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. 产品 product
-- ----------------------------------------------------------------------------
CREATE TABLE product (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    product_code VARCHAR(32)  NOT NULL COMMENT '产品编码',
    product_name VARCHAR(64)  NOT NULL COMMENT '产品名称',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_product_code (product_code)
) ENGINE = InnoDB COMMENT = '产品主数据';

-- ----------------------------------------------------------------------------
-- 2. 机台 machine
--    并发要点（NFR-03）：容量扣减使用条件原子更新，不依赖应用层判断：
--      UPDATE machine SET current_qty = current_qty + 1
--       WHERE id = ? AND current_qty < max_qty;   -- 影响行数=0 即容量已满
--    机台状态遵循 SEMI E10：RUN / IDLE / DOWN / PM
-- ----------------------------------------------------------------------------
CREATE TABLE machine (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    machine_code VARCHAR(32) NOT NULL COMMENT '机台编码',
    machine_name VARCHAR(64) NOT NULL COMMENT '机台名称',
    status       VARCHAR(16) NOT NULL DEFAULT 'IDLE' COMMENT '机台状态: RUN/IDLE/DOWN/PM (SEMI E10)',
    max_qty      INT NOT NULL DEFAULT 1 COMMENT '容量上限（可同时容纳 Lot 数）',
    current_qty  INT NOT NULL DEFAULT 0 COMMENT '当前在机 Lot 数',
    loaded_recipe_code VARCHAR(48) NULL COMMENT '当前装载 Recipe（code#version），进站一致性比对基准',
    version      INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_machine_code (machine_code),
    KEY idx_status (status)
) ENGINE = InnoDB COMMENT = '机台主数据';

-- ----------------------------------------------------------------------------
-- 3. 机台组 machine_group / machine_group_item
--    Route 的 Step 通过机台组绑定可加工机台集合
-- ----------------------------------------------------------------------------
CREATE TABLE machine_group (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    group_code   VARCHAR(32) NOT NULL COMMENT '机台组编码',
    group_name   VARCHAR(64) NOT NULL COMMENT '机台组名称',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_group_code (group_code)
) ENGINE = InnoDB COMMENT = '机台组';

CREATE TABLE machine_group_item (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    group_id    BIGINT UNSIGNED NOT NULL COMMENT '机台组 ID',
    machine_id  BIGINT UNSIGNED NOT NULL COMMENT '机台 ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_group_machine (group_id, machine_id),
    KEY idx_machine (machine_id)
) ENGINE = InnoDB COMMENT = '机台组成员';

-- ----------------------------------------------------------------------------
-- 4. 工艺路线 route / route_step
--    版本化（FR-01-2）：已投产 Route 修改产生新版本，历史 Lot 锁定旧版本
-- ----------------------------------------------------------------------------
CREATE TABLE route (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    route_code  VARCHAR(32) NOT NULL COMMENT '路线编码',
    route_name  VARCHAR(64) NOT NULL COMMENT '路线名称',
    version     INT NOT NULL DEFAULT 1 COMMENT '路线版本，投产前可改，投产后修改须升版本',
    product_id  BIGINT UNSIGNED NULL COMMENT '绑定产品（可空=通用路线）',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_route_version (route_code, version),
    KEY idx_product (product_id)
) ENGINE = InnoDB COMMENT = '工艺路线（版本化）';

CREATE TABLE route_step (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    route_id          BIGINT UNSIGNED NOT NULL COMMENT '所属路线 ID',
    step_seq          INT NOT NULL COMMENT '工序序号，从 1 递增',
    step_code         VARCHAR(32) NOT NULL COMMENT '工序编码',
    step_name         VARCHAR(64) NOT NULL COMMENT '工序名称',
    machine_group_id  BIGINT UNSIGNED NOT NULL COMMENT '可加工机台组',
    default_recipe_id BIGINT UNSIGNED NULL COMMENT '默认 Recipe（可空）',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_route_step (route_id, step_seq),
    KEY idx_machine_group (machine_group_id)
) ENGINE = InnoDB COMMENT = '工艺路线工序';

-- ----------------------------------------------------------------------------
-- 5. 产品配方 recipe
--    与（产品, 工序）绑定、版本化（FR-01-3）；进站时按版本级比对（FR-05-2）
-- ----------------------------------------------------------------------------
CREATE TABLE recipe (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    recipe_code   VARCHAR(32) NOT NULL COMMENT '配方编码',
    recipe_name   VARCHAR(64) NOT NULL COMMENT '配方名称',
    version       INT NOT NULL DEFAULT 1 COMMENT '配方版本',
    product_id    BIGINT UNSIGNED NOT NULL COMMENT '产品 ID',
    route_step_id BIGINT UNSIGNED NOT NULL COMMENT '工序 ID（配方与工序绑定）',
    param_digest  VARCHAR(255) NULL COMMENT '参数摘要（用于一致性比对展示）',
    created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_recipe_version (recipe_code, version),
    UNIQUE KEY uk_product_step_version (product_id, route_step_id, version),
    KEY idx_route_step (route_step_id)
) ENGINE = InnoDB COMMENT = '产品配方（版本化）';

-- ----------------------------------------------------------------------------
-- 6. 批次 lot（核心表）
--    状态机: CREATED / WAITING / PROCESSING / HELD / DONE（见状态机设计 §2）
--    并发要点（NFR-01）：乐观锁最终防线：
--      UPDATE lot SET status = ?, current_step_seq = ?, version = version + 1
--       WHERE id = ? AND version = ?;   -- 影响行数=0 即并发冲突，按 409 处理
--    Split/Merge（T8/T9）：子 Lot 记 parent_lot_id，来源链由 lot_state_history 事件补全
-- ----------------------------------------------------------------------------
CREATE TABLE lot (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    lot_id            VARCHAR(32) NOT NULL COMMENT '批次业务编号，全局唯一',
    product_id        BIGINT UNSIGNED NOT NULL COMMENT '产品 ID',
    route_id          BIGINT UNSIGNED NOT NULL COMMENT '工艺路线 ID（创建时锁定版本）',
    route_version     INT NOT NULL COMMENT '锁定的路线版本',
    current_step_seq  INT NULL COMMENT '当前/待加工工序序号（WAITING 态表示待加工工序）',
    qty               INT NOT NULL COMMENT '晶圆数量',
    status            VARCHAR(16) NOT NULL DEFAULT 'CREATED' COMMENT '状态: CREATED/WAITING/PROCESSING/HELD/DONE',
    current_machine_id BIGINT UNSIGNED NULL COMMENT '在机机台 ID（PROCESSING 态非空）',
    parent_lot_id     VARCHAR(32) NULL COMMENT '父批次（Split 产生的子批次指向原批次）',
    version           INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_lot_id (lot_id),
    KEY idx_status (status),
    KEY idx_product_status (product_id, status),
    KEY idx_parent (parent_lot_id)
) ENGINE = InnoDB COMMENT = '晶圆批次';

-- ----------------------------------------------------------------------------
-- 7. 批次状态历史 lot_state_history（FR-02-2 / NFR-06，只增不改）
--    幂等防重：同一 Lot 的同一 requestId 只允许落一条过账历史
--    轨迹重放：按 (lot_id, created_at) 读取即可完整重放状态机轨迹
-- ----------------------------------------------------------------------------
CREATE TABLE lot_state_history (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    lot_id         VARCHAR(32) NOT NULL COMMENT '批次编号',
    event          VARCHAR(32) NOT NULL COMMENT '事件: RELEASE/TRACK_IN/TRACK_OUT/HOLD/RELEASE_HOLD/SPLIT/MERGE',
    from_status    VARCHAR(16) NULL COMMENT '前状态（SPLIT/MERGE 等同态事件与目标态相同）',
    to_status      VARCHAR(16) NOT NULL COMMENT '后状态',
    machine_id     BIGINT UNSIGNED NULL COMMENT '关联机台（进站/出站时记录）',
    operator       VARCHAR(64) NOT NULL COMMENT '操作人（系统动作为 SYSTEM）',
    request_id     VARCHAR(64) NOT NULL COMMENT '客户端请求幂等 ID',
    before_version INT NOT NULL COMMENT '变更前 lot.version',
    after_version  INT NOT NULL COMMENT '变更后 lot.version',
    remark         VARCHAR(255) NULL COMMENT '备注（Hold 原因等）',
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_lot_request (lot_id, request_id),
    KEY idx_lot_time (lot_id, created_at)
) ENGINE = InnoDB COMMENT = '批次状态流转历史（只增不改）';

-- ----------------------------------------------------------------------------
-- 8. 暂扣记录 hold_record（T5/T6/T7，FR-02-5 / FR-04-4）
--    来源区分: MANUAL 手动 / AUTO_QTIME Q-Time 自动；放行即闭合，不删行
-- ----------------------------------------------------------------------------
CREATE TABLE hold_record (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    lot_id         VARCHAR(32) NOT NULL COMMENT '批次编号',
    source         VARCHAR(16) NOT NULL COMMENT '来源: MANUAL / AUTO_QTIME',
    reason_code    VARCHAR(32) NOT NULL COMMENT '原因码: EQUIPMENT_ABNORMAL/QTIME_EXPIRED/MANUAL_QUALITY 等',
    reason_detail  VARCHAR(255) NULL COMMENT '原因说明',
    qtime_task_id  BIGINT UNSIGNED NULL COMMENT '关联 Q-Time 任务（自动 Hold 时回填）',
    operator       VARCHAR(64) NOT NULL COMMENT '执行暂扣的操作人（系统动作为 SYSTEM）',
    opened_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '暂扣时间',
    closed_at      DATETIME(3) NULL COMMENT '放行时间（NULL=暂扣中）',
    close_operator VARCHAR(64) NULL COMMENT '放行操作人',
    PRIMARY KEY (id),
    KEY idx_lot_open (lot_id, closed_at),
    KEY idx_open (closed_at)
) ENGINE = InnoDB COMMENT = '暂扣记录';

-- ----------------------------------------------------------------------------
-- 9. Q-Time 规则 qtime_rule（FR-04-1）
--    按 路线版本 + 工序区间 配置预警阈值与硬超时阈值
-- ----------------------------------------------------------------------------
CREATE TABLE qtime_rule (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    route_id        BIGINT UNSIGNED NOT NULL COMMENT '路线 ID',
    route_version   INT NOT NULL COMMENT '路线版本',
    from_step_seq   INT NOT NULL COMMENT '起点工序（TrackOut 时）',
    to_step_seq     INT NOT NULL COMMENT '终点工序（下次 TrackIn 前）',
    warning_minutes INT NOT NULL COMMENT '预警阈值（分钟）',
    timeout_minutes INT NOT NULL COMMENT '硬超时阈值（分钟，超时自动 Hold）',
    enabled         TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule (route_id, route_version, from_step_seq, to_step_seq),
    CONSTRAINT chk_rule_window CHECK (timeout_minutes > warning_minutes)
) ENGINE = InnoDB COMMENT = 'Q-Time 监控规则';

-- ----------------------------------------------------------------------------
-- 10. Q-Time 任务 qtime_task（FR-04-2~5，D3 决策：先落库、再投递）
--     与状态转移同事务写入本表 → 投递器异步写 Redis ZSet → 到点扫描触发；
--     Redis 数据丢失可依本表重建，故障不误 Hold
-- ----------------------------------------------------------------------------
CREATE TABLE qtime_task (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    lot_id          VARCHAR(32) NOT NULL COMMENT '批次编号',
    qtime_rule_id   BIGINT UNSIGNED NOT NULL COMMENT '命中的规则 ID',
    waiting_step_seq INT NOT NULL COMMENT '等待的工序序号',
    due_warning_at  DATETIME(3) NOT NULL COMMENT '预警到期时间',
    due_timeout_at  DATETIME(3) NOT NULL COMMENT '硬超时到期时间',
    status          VARCHAR(16) NOT NULL DEFAULT 'REGISTERED' COMMENT '状态: REGISTERED/WARNING/EXPIRED/CANCELLED/DONE',
    registered_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '注册时间（与状态转移同事务）',
    dispatched_at   DATETIME(3) NULL COMMENT '投递 Redis ZSet 时间',
    triggered_at    DATETIME(3) NULL COMMENT '预警/超时实际触发时间',
    cancelled_at    DATETIME(3) NULL COMMENT '取消时间（TrackIn/Hold/完工时）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_lot_step_active (lot_id, waiting_step_seq, registered_at),
    KEY idx_scan (status, due_timeout_at),
    KEY idx_lot (lot_id)
) ENGINE = InnoDB COMMENT = 'Q-Time 监控任务（先落库再投递）';

-- ----------------------------------------------------------------------------
-- 11. 事件待发表 event_outbox（D4 决策：事务提交后发 Kafka，失败留表补偿）
--     本地表模式（Outbox）：过账事务内写入，独立投递器发送成功后置 SENT
-- ----------------------------------------------------------------------------
CREATE TABLE event_outbox (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    event_type   VARCHAR(32) NOT NULL COMMENT '事件类型: LOT_STATUS_CHANGED/QTIME_WARNING 等',
    aggregate_id VARCHAR(32) NOT NULL COMMENT '聚合根业务 ID（如 lot_id）',
    payload      JSON NOT NULL COMMENT '事件消息体',
    status       VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING/SENT/FAILED',
    retry_count  INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    sent_at      DATETIME(3) NULL COMMENT '发送成功时间',
    PRIMARY KEY (id),
    KEY idx_dispatch (status, id)
) ENGINE = InnoDB COMMENT = 'Kafka 事件待发表（Outbox 模式）';
