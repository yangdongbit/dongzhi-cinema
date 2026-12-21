import { reactive } from 'vue'
import { getUserInfo, logout as apiLogout, type User } from '@/api/user'

/** 全局登录状态（登录态在后端 Session，这里只是缓存展示用） */
export const userStore = reactive({
  user: null as User | null,
  loaded: false,

  /** 页面加载时问一次后端：我登录了吗 */
  async fetchUser() {
    try {
      const { data: res } = await getUserInfo()
      this.user = res.code === 200 ? res.data : null
    } catch {
      this.user = null
    } finally {
      this.loaded = true
    }
  },

  /** 账号密码登录已移除：本站只支持 QQ 扫码登录 */

  async logout() {
    try {
      await apiLogout()
    } finally {
      this.user = null
    }
  },
})
