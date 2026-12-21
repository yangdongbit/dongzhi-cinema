<script setup lang="ts">
// 个人中心入口组件：点击跳转个人中心页
</script>

<template>
  <RouterLink to="/profile" class="profile-entry" active-class="active">个人中心</RouterLink>
</template>

<style scoped>
.profile-entry {
  padding: 6px 12px;
  border: 1px solid var(--border);
  border-radius: 8px;
  color: var(--text-2);
  font-size: 13px;
  transition: 0.2s;
}
.profile-entry:hover,
.profile-entry.active {
  color: var(--text);
  background: var(--card);
}
</style>
