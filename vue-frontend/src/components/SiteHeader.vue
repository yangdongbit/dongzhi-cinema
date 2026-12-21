<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { userStore } from '@/stores/user'
import ProfileEntry from '@/components/ProfileEntry.vue'

const menuOpen = ref(false)
const userAreaRef = ref<HTMLElement | null>(null)

function toggleMenu() {
  menuOpen.value = !menuOpen.value
}

function closeMenu() {
  menuOpen.value = false
}

function onLogout() {
  closeMenu()
  userStore.logout()
}

// 点击下拉框以外的地方自动收起
function onDocClick(e: MouseEvent) {
  if (userAreaRef.value && !userAreaRef.value.contains(e.target as Node)) {
    closeMenu()
  }
}
onMounted(() => document.addEventListener('click', onDocClick))
onUnmounted(() => document.removeEventListener('click', onDocClick))
</script>

<template>
  <header class="site-header">
    <div class="inner">
      <RouterLink to="/" class="logo">
        <span class="logo-text">冬至<em>放映厅</em></span>
      </RouterLink>

      <nav class="nav">
        <RouterLink to="/" class="nav-item" exact-active-class="active">首页</RouterLink>
        <RouterLink to="/category/movie" class="nav-item" active-class="active">电影</RouterLink>
        <RouterLink to="/category/tv" class="nav-item" active-class="active">电视剧</RouterLink>
        <RouterLink to="/category/anime" class="nav-item" active-class="active">动漫</RouterLink>
      </nav>

      <div class="user-area" ref="userAreaRef">
        <template v-if="userStore.user">
          <button class="avatar-btn" @click="toggleMenu" title="打开菜单">
            <img
              class="avatar"
              :src="userStore.user.avatar || 'https://q.qlogo.cn/g?b=qq&nk=0&s=100'"
              alt="头像"
              referrerpolicy="no-referrer"
            />
            <span class="nickname">{{ userStore.user.nickname }}</span>
            <span class="caret" :class="{ open: menuOpen }"></span>
          </button>

          <transition name="drop">
            <div v-if="menuOpen" class="dropdown">
              <div class="dropdown-header">
                <img
                  class="avatar lg"
                  :src="userStore.user.avatar || 'https://q.qlogo.cn/g?b=qq&nk=0&s=100'"
                  alt="头像"
                  referrerpolicy="no-referrer"
                />
                <span class="dropdown-name">{{ userStore.user.nickname }}</span>
              </div>
              <ProfileEntry class="dropdown-item" @click="closeMenu" />
              <button class="dropdown-item danger" @click="onLogout">退出</button>
            </div>
          </transition>
        </template>
        <RouterLink v-else to="/login" class="btn-qq">登录</RouterLink>
      </div>
    </div>
  </header>
</template>

<style scoped>
.site-header {
  position: sticky;
  top: 0;
  z-index: 100;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--border);
}
.inner {
  max-width: 1200px;
  margin: 0 auto;
  padding: 0 20px;
  height: 64px;
  display: flex;
  align-items: center;
  gap: 32px;
}
.logo {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 22px;
  font-weight: 700;
}
.logo-text em {
  font-style: normal;
  background: linear-gradient(90deg, var(--accent), var(--accent-2));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.nav {
  display: flex;
  gap: 4px;
  flex: 1;
}
.nav-item {
  padding: 6px 14px;
  border-radius: 8px;
  color: var(--text-2);
  font-size: 15px;
  transition: 0.2s;
}
.nav-item:hover {
  color: var(--text);
  background: var(--card);
}
.nav-item.active {
  color: var(--text);
  font-weight: 600;
}
.user-area {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
}
.avatar-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px 4px 4px;
  border: none;
  border-radius: 24px;
  background: transparent;
  cursor: pointer;
  transition: 0.2s;
}
.avatar-btn:hover {
  background: var(--card);
}
.avatar {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 2px solid var(--border);
  object-fit: cover;
}
.avatar.lg {
  width: 44px;
  height: 44px;
}
.caret {
  width: 0;
  height: 0;
  border-left: 4px solid transparent;
  border-right: 4px solid transparent;
  border-top: 5px solid var(--text-2);
  transition: transform 0.2s;
}
.caret.open {
  transform: rotate(180deg);
}
.dropdown {
  position: absolute;
  top: calc(100% + 10px);
  right: 0;
  min-width: 180px;
  padding: 8px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
}
.dropdown-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px 12px;
  margin-bottom: 6px;
  border-bottom: 1px solid var(--border);
}
.dropdown-name {
  font-size: 14px;
  font-weight: 600;
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 下拉项统一样式（含 ProfileEntry 组件） */
.dropdown :deep(.dropdown-item) {
  display: block;
  width: 100%;
  padding: 9px 12px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-2);
  font-size: 14px;
  text-align: left;
  cursor: pointer;
  transition: 0.15s;
}
.dropdown :deep(.dropdown-item:hover) {
  background: var(--card);
  color: var(--text);
}
.dropdown .dropdown-item.danger:hover {
  background: #fef2f2;
  color: #dc2626;
}
.drop-enter-active,
.drop-leave-active {
  transition: opacity 0.15s, transform 0.15s;
}
.drop-enter-from,
.drop-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}
.nickname {
  font-size: 14px;
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.btn-qq {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 18px;
  border: none;
  border-radius: 20px;
  background: var(--qq-blue);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  transition: 0.2s;
}
.btn-qq:hover {
  filter: brightness(1.1);
  transform: translateY(-1px);
}
@media (max-width: 720px) {
  .nav {
    display: none;
  }
  .inner {
    justify-content: space-between;
  }
}
</style>
