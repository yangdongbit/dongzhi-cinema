import axios from 'axios'

/**
 * 统一请求实例：
 * - 开发时走 Vite 代理（/java → Tomcat 8080，/video → Python 8000）
 * - withCredentials 让浏览器带上 JSESSIONID Cookie（Session 登录态）
 */
const request = axios.create({
  timeout: 15000,
  withCredentials: true,
})

// 后端统一返回结构：{ code, msg, data }
export interface ApiResult<T = unknown> {
  code: number
  msg: string
  data: T
}

request.interceptors.response.use(
  (res) => res,
  (err) => {
    // 401 等错误也交给调用方按 code 处理，这里只兜底网络错误
    if (err.response) return Promise.resolve(err.response)
    return Promise.reject(err)
  },
)

export default request
