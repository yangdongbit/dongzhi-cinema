<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import VideoCard, { type VideoItem } from '@/components/VideoCard.vue'
import { getHomeFeed, categoryName, type FeedVideo } from '@/api/home'

const route = useRoute()

/** 当前分类中文名，如 /category/movie → 电影 */
const catName = computed(() => categoryName[route.params.type as string] ?? '全部')

/** 数据来自后端 /api/home/feed，按分类过滤（读库毫秒级） */
const all = ref<FeedVideo[]>([])
const loading = ref(true)
const loadError = ref('')

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const { data: res } = await getHomeFeed(50)
    if (res.code === 200) all.value = res.data.list
    else loadError.value = res.msg
  } catch {
    loadError.value = '连不上后端，确认 Tomcat 已启动（8080）'
  } finally {
    loading.value = false
  }
}
onMounted(load)
watch(() => route.params.type, () => window.scrollTo({ top: 0 }))

const cards = computed<VideoItem[]>(() =>
  all.value
    .filter((v) => v.category === catName.value)
    .map((v) => ({
      name: v.title,
      cover: v.poster || undefined,
      year: v.year ? String(v.year) : undefined,
      score: v.rating != null ? String(v.rating) : undefined,
      cls: v.category,
      remarks: v.reason || undefined,
    })),
)
</script>

<template>
  <main class="category">
    <div class="head">
      <h1>{{ catName }}</h1>
      <span class="count">共 {{ cards.length }} 部</span>
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="loadError" class="empty">{{ loadError }}</div>
    <div v-else-if="cards.length" class="grid">
      <VideoCard v-for="v in cards" :key="v.name" :video="v" />
    </div>
    <div v-else class="empty">该分类暂无影片，去首页看看其他分类吧</div>

  </main>
</template>

<style scoped>
.category {
  max-width: 1200px;
  margin: 0 auto;
  padding: 32px 20px 60px;
}
.head {
  display: flex;
  align-items: baseline;
  gap: 14px;
  margin-bottom: 24px;
}
.head h1 {
  font-size: 28px;
  font-weight: 800;
  border-left: 5px solid var(--accent);
  padding-left: 14px;
}
.count {
  color: var(--text-2);
  font-size: 14px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 18px;
}
.empty {
  padding: 80px 0;
  text-align: center;
  color: var(--text-2);
  font-size: 15px;
}
.tip {
  margin-top: 16px;
  font-size: 12px;
  color: #9ca3af;
}
@media (max-width: 1024px) {
  .grid {
    grid-template-columns: repeat(4, 1fr);
  }
}
@media (max-width: 720px) {
  .grid {
    grid-template-columns: repeat(3, 1fr);
    gap: 12px;
  }
}
@media (max-width: 480px) {
  .grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
