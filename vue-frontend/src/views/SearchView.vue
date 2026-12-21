<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import VideoCard, { type VideoItem } from '@/components/VideoCard.vue'
import { searchVideos, type SearchVideo } from '@/api/home'

const route = useRoute()
const router = useRouter()
const wd = computed(() => String(route.query.wd ?? '').trim())

/** 搜索框：回填当前关键词，回车/点按钮改路由 wd → watch 自动重新搜索 */
const keyword = ref(wd.value)
watch(wd, (v) => { keyword.value = v })
function onSearch() {
  const w = keyword.value.trim()
  if (!w || w === wd.value) return
  router.push({ path: '/search', query: { wd: w } })
}

const list = ref<SearchVideo[]>([])
const total = ref(0)
const mainCount = ref(0)
const backupCount = ref(0)
const loading = ref(false)
const error = ref('')
const degraded = ref(false)

async function doSearch() {
  if (!wd.value) return
  loading.value = true
  error.value = ''
  degraded.value = false
  list.value = []
  try {
    // 主源+备用源一次全返回；URL 带 local=1 时强制本地兜底（演示降级）
    const { data: res } = await searchVideos(wd.value, undefined, 1, route.query.local === '1')
    if (res.code === 200) {
      list.value = res.data.list
      total.value = res.data.total
      mainCount.value = res.data.mainCount ?? 0
      backupCount.value = res.data.backupCount ?? 0
      degraded.value = (res.data as { degraded?: boolean }).degraded === true
    } else {
      error.value = res.msg
    }
  } catch {
    error.value = '搜索超时或后端未启动，请稍后重试'
  } finally {
    loading.value = false
  }
}

watch(wd, doSearch, { immediate: true })

const cards = computed<VideoItem[]>(() =>
  list.value.map((v) => ({
    name: v.name,
    cover: v.cover || undefined,
    remarks: v.remarks || undefined,
    year: v.year || undefined,
    area: v.area || undefined,
    score: v.score || undefined,
    cls: v.class || undefined,
  })),
)
</script>

<template>
  <main class="search">
    <div class="head">
      <h1>“{{ wd }}” 的搜索结果</h1>
      <span v-if="!loading && !error" class="count">
        共 {{ total }} 部 · 主源 {{ mainCount }} · 备用源 {{ backupCount }}
      </span>
    </div>

    <div class="search-box">
      <input
        v-model="keyword"
        type="text"
        placeholder="换个关键词继续搜… 例如：庆余年"
        @keyup.enter="onSearch"
      />
      <button class="btn-search" @click="onSearch">搜 索</button>
    </div>

    <div v-if="degraded && !loading && !error" class="degraded">
      上游资源站暂不可用，已降级为本地片库结果；播放过的影片仍可正常播放。
    </div>
    <div v-if="loading" class="state">
      正在全网找片…首次搜索需要 5~20 秒安全校验，请稍候
    </div>
    <div v-else-if="error" class="state">
      {{ error }}
      <button class="retry" @click="doSearch">重试</button>
    </div>
    <div v-else-if="cards.length" class="grid">
      <VideoCard v-for="v in cards" :key="v.name + v.year" :video="v" />
    </div>
    <div v-else class="state">没找到相关影片，换个关键词试试</div>
  </main>
</template>

<style scoped>
.search {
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
  font-size: 26px;
  font-weight: 800;
  border-left: 5px solid var(--accent);
  padding-left: 14px;
}
.count {
  color: var(--text-2);
  font-size: 14px;
}
.search-box {
  display: flex;
  max-width: 560px;
  margin-bottom: 26px;
  border: 2px solid var(--accent);
  border-radius: 24px;
  overflow: hidden;
  background: var(--bg-soft);
}
.search-box input {
  flex: 1;
  border: none;
  outline: none;
  background: transparent;
  color: var(--text);
  padding: 11px 20px;
  font-size: 14px;
}
.search-box input::placeholder {
  color: #9ca3af;
}
.btn-search {
  border: none;
  padding: 0 28px;
  background: linear-gradient(90deg, var(--accent), var(--accent-2));
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 3px;
  cursor: pointer;
}
.btn-search:hover {
  filter: brightness(1.1);
}
.grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 18px;
}
.state {
  padding: 80px 0;
  text-align: center;
  color: var(--text-2);
  font-size: 15px;
}
.retry {
  margin-left: 12px;
  padding: 6px 18px;
  border-radius: 8px;
  border: 1px solid var(--accent);
  background: transparent;
  color: var(--accent);
}
.degraded {
  margin: 0 0 18px;
  padding: 10px 16px;
  border-radius: 10px;
  border: 1px solid #f59e0b;
  background: rgba(245, 158, 11, 0.12);
  color: #b45309;
  font-size: 14px;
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
