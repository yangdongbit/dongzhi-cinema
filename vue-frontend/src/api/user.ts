import request, { type ApiResult } from '@/utils/request'

/** 与后端 video 库 user 表对应 */
export interface User {
  id: number
  nickname: string
  avatar: string
  gender?: string
  qqNumber?: string
  lastLoginAt?: string
  createdAt?: string
}

/** 获取当前登录用户（未登录时 code=401） */
export function getUserInfo() {
  return request.get<ApiResult<User>>('/java/api/user/info')
}

/** 获取 QQ 扫码页地址（拿到 loginUrl 后整页跳转过去扫码） */
export function getQqLoginUrl() {
  return request.get<ApiResult<{ loginUrl: string }>>('/java/api/qq/login')
}

/** 退出登录（销毁 Session） */
export function logout() {
  return request.get<ApiResult<null>>('/java/api/logout')
}

/** 测试接口：/api/hello，返回「杨冬你好」 */
export function sayHello() {
  return request.get<ApiResult<{ message: string; time: number }>>('/java/api/hello')
}
