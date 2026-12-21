import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '@/views/HomeView.vue'
import CategoryView from '@/views/CategoryView.vue'
import LoginView from '@/views/LoginView.vue'
import ProfileView from '@/views/ProfileView.vue'
import SearchView from '@/views/SearchView.vue'

import { userStore } from '@/stores/user'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/category/:type', name: 'category', component: CategoryView },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/profile', name: 'profile', component: ProfileView },
    { path: '/search', name: 'search', component: SearchView },
    // 播放页懒加载：hls.js 体积较大，只在进播放页时才下载
    { path: '/play', name: 'play', component: () => import('@/views/PlayView.vue') },
  ],
  scrollBehavior() {
    return { top: 0 }
  },
})

// 已登录用户再进登录页 → 直接回首页
router.beforeEach(async (to) => {
  if (to.name === 'login') {
    if (!userStore.loaded) await userStore.fetchUser()
    if (userStore.user) return { path: '/' }
  }
})

export default router
