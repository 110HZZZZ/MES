# 高并发半导体晶圆制造 MES 核心流转引擎 开发指南

#架构要点
Vue3 → REST → 过账引擎 → Redis 锁 → 防呆规则链(短路校验)
     → 状态机转移(乐观锁) → 容量原子更新 → 写历史/Q-Time任务
     → 提交事务 → 发 Kafka → 释放锁

* **技术栈**：Java 17 + Spring Boot + MyBatis-Plus + MySQL 8 + Redis + Kafka + Vue3。
* **核心功能**：
  1. 实现工厂建模（机台、工艺路线、产品配方）与 Lot 全生命周期状态机（Track-In / Track-Out / Split / Merge / Hold）。
  2. 引入 **Redis 分布式锁 + 数据库乐观锁**，解决高并发下同一 Lot 重复过账及设备容量超限问题。
  3. 设计 **Q-Time 超时监控引擎**（基于 Redis 延迟队列或 Kafka），在晶圆超时前自动预警并触发系统自动 Hold。
  4. 引入 **规则引擎（如 Drools 或自研策略模式）** 实现进站前防呆校验（机台状态校验、Recipe 一致性比对）。