/** Lot 状态（与后端 LotStatus 枚举对齐） */
export const LOT_STATUS = {
  CREATED: { label: '已创建', color: 'default' },
  WAITING: { label: '待加工', color: 'blue' },
  PROCESSING: { label: '加工中', color: 'green' },
  HELD: { label: '暂扣', color: 'orange' },
  DONE: { label: '完工', color: 'purple' }
}

/** 机台状态（SEMI E10，与后端 MachineStatus 枚举对齐） */
export const MACHINE_STATUS = {
  RUN: { label: '生产中', color: 'green' },
  IDLE: { label: '空闲', color: 'blue' },
  DOWN: { label: '故障停机', color: 'red' },
  PM: { label: '预防性维护', color: 'orange' }
}

/** 状态流转历史事件 */
export const LOT_EVENT = {
  RELEASE: 'Release 投料',
  TRACK_IN: 'Track-In 进站',
  TRACK_OUT: 'Track-Out 出站',
  HOLD: 'Hold 暂扣',
  RELEASE_HOLD: 'Release-Hold 放行'
}

/** Hold 来源 */
export const HOLD_SOURCE = {
  MANUAL: '人工暂扣',
  AUTO_QTIME: 'Q-Time 自动'
}
