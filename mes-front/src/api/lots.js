import request, { genRequestId } from './request'

/** Lot 分页查询 */
export const pageLots = (pageNum = 1, pageSize = 20, status) =>
  request.get('/lots', { params: { pageNum, pageSize, status } })

/** Lot 详情 + 状态流转轨迹 */
export const getLotDetail = (lotId) => request.get(`/lots/${lotId}`)

/** 创建 Lot */
export const createLot = (data) => request.post('/lots', data)

/** Release 投料（T1：CREATED → WAITING） */
export const releaseLot = (lotId, operator) =>
  request.post(`/lots/${lotId}/release`, { requestId: genRequestId(), operator })

/** Track-In 进站（T2） */
export const trackInLot = (lotId, machineId, operator) =>
  request.post(`/lots/${lotId}/track-in`, { machineId, requestId: genRequestId(), operator })

/** Track-Out 出站（T3/T4） */
export const trackOutLot = (lotId, operator) =>
  request.post(`/lots/${lotId}/track-out`, { requestId: genRequestId(), operator })

/** Hold 暂扣（T5/T6） */
export const holdLot = (lotId, data) =>
  request.post(`/lots/${lotId}/hold`, { ...data, requestId: genRequestId() })

/** Release-Hold 放行（T7） */
export const releaseHoldLot = (lotId, operator) =>
  request.post(`/lots/${lotId}/release-hold`, { requestId: genRequestId(), operator })
