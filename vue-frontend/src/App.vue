<script setup lang="ts">
import { onMounted } from 'vue'
import SiteHeader from '@/components/SiteHeader.vue'
import { userStore } from '@/stores/user'

onMounted(() => {
  // 问后端 Session：当前是否已登录（Cookie 自动携带）
  userStore.fetchUser()
})

</script>

<template>
  <SiteHeader />
  <RouterView />
  <footer class="site-footer">
    <p>冬至放映厅</p>
  </footer>
</template>

<style scoped>
.site-footer {
  border-top: 1px solid var(--border);
  padding: 24px 20px;
  text-align: center;
  color: #9ca3af;
  font-size: 13px;
}
</style>
