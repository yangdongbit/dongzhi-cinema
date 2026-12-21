<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getQqLoginUrl } from '@/api/user'
import { userStore } from '@/stores/user'

const router = useRouter()
const route = useRoute()
const tip = ref('')
const tipError = ref(false)
const loading = ref(false)

/** 扫码回调回来后：/login?qq=ok 或 /login?qq=fail&msg=xxx */
onMounted(async () => {
  const qq = route.query.qq
  if (qq === 'ok') {
    await userStore.fetchUser()
    if (userStore.user) {
      router.replace('/')
      return
    }
    tip.value = '登录态获取失败，请重试'
    tipError.value = true
  } else if (qq === 'fail') {
    tip.value = (route.query.msg as string) || 'QQ 登录失败，请重试'
    tipError.value = true
  }
  // 清掉 URL 上的回调参数
  if (qq) router.replace({ query: {} })
})

/** 向后端要扫码页地址，整页跳转过去 */
async function onQqLogin() {
  loading.value = true
  tip.value = ''
  try {
    const { data: res } = await getQqLoginUrl()
    if (res.code === 200 && res.data?.loginUrl) {
      window.location.href = res.data.loginUrl
      return
    }
    tip.value = res.msg || '获取扫码地址失败'
    tipError.value = true
  } catch {
    tip.value = '后端未启动或网络异常'
    tipError.value = true
  } finally {
    loading.value = false
  }
}

function goHome() {
  router.push('/')
}
</script>

<template>
  <div class="login-page">
    <!-- 背景光晕 -->
    <div class="glow glow-a"></div>
    <div class="glow glow-b"></div>

    <div class="login-card">
      <RouterLink to="/" class="brand">冬至<em>放映厅</em></RouterLink>
      <p class="slogan">登录，继续你的观影之旅</p>

      <!-- QQ 扫码：跳心月互联扫码页，扫码后回调后端 /qq/callback -->
      <button class="btn-qq-main" :disabled="loading" @click="onQqLogin">
        {{ loading ? '正在获取扫码地址…' : 'QQ 扫码登录' }}
      </button>
      <Transition name="fade">
        <p v-if="tip" class="qq-tip" :class="{ error: tipError }">{{ tip }}</p>
      </Transition>

      <p class="hint">使用手机 QQ 扫码，安全快捷登录</p>

      <button class="btn-back" @click="goHome">返回首页</button>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  min-height: calc(100vh - 64px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 16px;
  overflow: hidden;
}
.glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  pointer-events: none;
}
.glow-a {
  width: 420px;
  height: 420px;
  top: -120px;
  left: 12%;
  background: rgba(249, 115, 22, 0.1);
}
.glow-b {
  width: 380px;
  height: 380px;
  bottom: -100px;
  right: 10%;
  background: rgba(59, 130, 246, 0.08);
}

.login-card {
  position: relative;
  width: 100%;
  max-width: 400px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 20px;
  box-shadow: 0 20px 60px rgba(15, 23, 42, 0.08);
  padding: 48px 36px 32px;
  text-align: center;
}
.brand {
  font-size: 26px;
  font-weight: 700;
  color: var(--text);
}
.brand em {
  font-style: normal;
  background: linear-gradient(90deg, var(--accent), var(--accent-2));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.slogan {
  margin: 8px 0 32px;
  font-size: 14px;
  color: var(--text-2);
}

.btn-qq-main {
  width: 100%;
  padding: 14px;
  border: none;
  border-radius: 12px;
  background: #1a1a1a;
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 1px;
  transition: 0.2s;
}
.btn-qq-main:hover {
  background: #333;
  transform: translateY(-1px);
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.15);
}
.qq-tip {
  margin-top: 12px;
  font-size: 12px;
  color: var(--accent);
}
.qq-tip.error {
  color: #ef4444;
}
.btn-qq-main:disabled {
  opacity: 0.6;
  cursor: not-allowed;
  transform: none;
}

.hint {
  margin-top: 20px;
  font-size: 12px;
  color: #9ca3af;
}

.btn-back {
  margin-top: 24px;
  border: none;
  background: none;
  font-size: 13px;
  color: var(--text-2);
  transition: 0.2s;
}
.btn-back:hover {
  color: var(--accent);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.25s;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
