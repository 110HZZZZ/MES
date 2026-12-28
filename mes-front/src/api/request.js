import axios from 'axios'
import { message } from 'ant-design-vue'

/**
 * 后端统一响应信封：{ code, message, data }
 * code = 00000 表示成功；业务异常同为 HTTP 200，仅 code 不同。
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 15000
})

request.interceptors.response.use(
  (resp) => {
    const body = resp.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === '00000') {
        return body.data
      }
      message.error(`${body.message || '请求失败'}（${body.code}）`)
      return Promise.reject(body)
    }
    return body
  },
  (err) => {
    message.error(err.response?.status ? `请求失败：HTTP ${err.response.status}` : '网络异常，请检查后端服务是否启动')
    return Promise.reject(err)
  }
)

/** 过账幂等请求 ID（客户端生成，全局唯一） */
export function genRequestId() {
  return crypto.randomUUID().replaceAll('-', '')
}

export default request
