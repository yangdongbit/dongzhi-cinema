<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { userStore } from '@/stores/user'
import VideoCard, { type VideoItem } from '@/components/VideoCard.vue'
import {
  getRecommend,
  generateRecommend,
  dislikeRecommend,
  getRecommendStatus,
  refreshRecommendPosters,
  getPosterStatus,
  type RecommendItem,
} from '@/api/recommend'

/**
 * 首页「为你推荐」：Agent 结合观看历史生成，固定 6 条。
 * 后端每 30 分钟自动为每个用户刷新（先补齐封面再落库，旧批次转 Redis 后物理删除），
 * 本组件轮询 /status：刷新完成（批次号变化）自动换新列表。
 */
const router = useRouter()

const recList = ref<RecommendItem[]>([])
const batchNo = ref('')
const recLoading = ref(true)
const recGenerating = ref(false) // 手动换一批（同步调大模型）
const bgRefreshing = ref(false) // 后台 30 分钟自动刷新中
const nextRefreshIn = ref(0) // 距下次自动刷新秒数
const recError = ref('')
const posterFilling = ref(false)

let statusTimer: ReturnType<typeof setTimeout> | null = null
let posterTimer: ReturnType<typeof setTimeout> | null = null
let posterStart = 0
let alive = true

/** 推荐 -> 卡片数据（和热门推荐同款卡片） */
function toCard(r: RecommendItem): VideoItem {
  return {
    name: r.title,
    cover: r.poster || undefined,
    year: r.year ? String(r.year) : undefined,
    score: r.rating != null ? String(r.rating) : undefined,
    cls: r.category,
    remarks: r.reason || undefined,
  }
}

async function loadRecommend() {
  recLoading.value = true
  recError.value = ''
  try {
    const { data: res } = await getRecommend()
    if (res.code === 200) {
      recList.value = res.data?.list ?? []
      batchNo.value = res.data?.batchNo ?? ''
      bgRefreshing.value = !!res.data?.refreshing
      nextRefreshIn.value = res.data?.nextRefreshIn ?? 0
      ensurePosters() // 极端情况上游没抓到封面 → 后台兜底补齐
      if (bgRefreshing.value) pollStatus()
    } else if (res.code !== 401) recError.value = res.msg || '加载推荐失败'
  } catch {
    recError.value = '加载推荐失败，请重试'
  } finally {
    recLoading.value = false
  }
}

/** 手动换一批（同步：调千问 + 落库前补齐封面，约半分钟到两分钟） */
async function generate() {
  if (recGenerating.value) return
  recGenerating.value = true
  recError.value = ''
  try {
    const { data: res } = await generateRecommend(6)
    if (res.code === 200) {
      recList.value = res.data?.list ?? []
      batchNo.value = res.data?.batchNo ?? batchNo.value
      nextRefreshIn.value = 30 * 60
      ensurePosters()
    } else recError.value = res.msg || '生成推荐失败'
  } catch {
    recError.value = '生成推荐超时或失败，请重试'
  } finally {
    recGenerating.value = false
  }
}

/** 不感兴趣：软删除 + Redis 黑名单，Agent 之后不再推这部片 */
async function dislike(item: RecommendItem) {
  try {
    const { data: res } = await dislikeRecommend(item.id)
    if (res.code === 200) recList.value = recList.value.filter((r) => r.id !== item.id)
    else recError.value = res.msg || '操作失败'
  } catch {
    recError.value = '操作失败，请重试'
  }
}

/** 30 分钟自动刷新轮询：每 8 秒查一次轻量状态，批次号变了就换新列表 */
function pollStatus() {
  if (statusTimer || !alive) return
  statusTimer = setTimeout(async () => {
    statusTimer = null
    try {
      const { data: res } = await getRecommendStatus()
      if (res.code === 200 && res.data) {
        bgRefreshing.value = res.data.refreshing
        nextRefreshIn.value = res.data.nextRefreshIn
        if (res.data.batchNo && res.data.batchNo !== batchNo.value) {
          // 后台生成完新批次 → 换新列表（封面已补齐）
          await loadRecommend()
          return
        }
      }
    } catch {
      /* 网络抖动下一轮再查 */
    }
    if (alive && bgRefreshing.value) pollStatus()
  }, 8000)
}

/* ---------- 海报兜底：落库前正常已补齐，这里处理上游偶发失败 ---------- */
async function ensurePosters() {
  if (posterTimer || !recList.value.some((r) => !r.poster)) return
  try {
    const { data: res } = await refreshRecommendPosters()
    if (res.code !== 200 || (res.data?.pending ?? 0) === 0) return
    posterFilling.value = true
    posterStart = Date.now()
    pollPosterStatus()
  } catch {
    /* 补海报失败不影响列表展示 */
  }
}

function pollPosterStatus() {
  posterTimer = setTimeout(async () => {
    posterTimer = null
    let done = Date.now() - posterStart > 4 * 60 * 1000
    try {
      const { data: res } = await getPosterStatus()
      if (res.code === 200 && res.data) {
        done = done || (!res.data.running && res.data.pending === 0)
        if (!done && !res.data.running && res.data.pending > 0) {
          await refreshRecommendPosters()
        }
      }
    } catch {
      /* 忽略，下轮再查 */
    }
    if (done) posterFilling.value = false
    await loadRecommend()
    if (!done && alive) pollPosterStatus()
  }, 6000)
}

onMounted(async () => {
  if (!userStore.loaded) await userStore.fetchUser()
  if (!userStore.user) {
    recLoading.value = false
    return
  }
  await loadRecommend()
})

// 登录/退出时同步刷新（比如从登录页跳回首页）
watch(
  () => userStore.user,
  (u) => {
    if (u) loadRecommend()
    else {
      recList.value = []
      batchNo.value = ''
      bgRefreshing.value = false
      if (statusTimer) { clearTimeout(statusTimer); statusTimer = null }
    }
  },
)

onUnmounted(() => {
  alive = false
  if (statusTimer) clearTimeout(statusTimer)
  if (posterTimer) clearTimeout(posterTimer)
})
</script>

<template>
  <!-- 未登录不显示本区块（首页热门推荐不受影响） -->
  <section v-if="userStore.user" class="rec-section">
    <div class="section-head">
      <h2>为你推荐</h2>
      <button class="btn-rec" :disabled="recGenerating" @click="generate">
        {{ recGenerating ? 'AI 生成中，约需半分钟…' : recList.length ? '换一批' : '生成推荐' }}
      </button>
      <span v-if="bgRefreshing" class="hint">AI 正在换新一批推荐…</span>
    </div>

    <div v-if="recGenerating" class="state">AI 正在分析你的观影口味，稍等半分钟…</div>
    <div v-else-if="recLoading" class="state">推荐加载中…</div>
    <div v-else-if="recError" class="state">
      {{ recError }}
      <button class="retry" @click="recList.length ? loadRecommend() : generate()">重试</button>
    </div>
    <div v-else-if="!recList.length" class="state">
      还没有专属推荐，点上方「生成推荐」，AI 会根据你的观看记录选片
    </div>
    <template v-else>
      <div class="grid">
        <div v-for="item in recList" :key="item.id" class="rec-cell">
          <VideoCard :video="toCard(item)" />
          <button class="dislike" title="之后不再推荐这部片" @click.stop="dislike(item)">不感兴趣</button>
        </div>
      </div>
      <p class="foot-hint">
        根据你的观看记录由 AI 生成，每 30 分钟自动换新一批
        <span v-if="posterFilling"> · 个别封面后台补齐中…</span>
      </p>
    </template>
  </section>
</template>

<style scoped>
.rec-section {
  margin-top: 40px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 18px;
}
.section-head h2 {
  font-size: 22px;
  font-weight: 700;
  border-left: 4px solid var(--accent);
  padding-left: 12px;
}
.hint {
  margin-right: auto; /* 提示语跟在按钮后，其余靠右 */
  font-size: 13px;
  color: var(--accent);
}
.btn-rec {
  margin-right: auto; /* 紧跟标题，与热门推荐的「换一批」位置一致 */
  padding: 6px 18px;
  border-radius: 16px;
  border: 1px solid var(--accent);
  background: rgba(249, 115, 22, 0.08);
  color: var(--accent);
  font-size: 13px;
  font-weight: 600;
  transition: 0.2s;
}
.btn-rec:hover:not(:disabled) {
  background: var(--accent);
  color: #fff;
  box-shadow: 0 2px 10px rgba(249, 115, 22, 0.35);
}
.btn-rec:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 18px;
}
.rec-cell {
  position: relative;
}
/* 「不感兴趣」平时隐藏，悬停卡片才出现（不占版面） */
.dislike {
  position: absolute;
  top: 8px;
  right: 8px;
  padding: 2px 10px;
  border: none;
  border-radius: 10px;
  background: rgba(0, 0, 0, 0.6);
  color: #fff;
  font-size: 11px;
  opacity: 0;
  transition: 0.2s;
}
.rec-cell:hover .dislike {
  opacity: 1;
}
.dislike:hover {
  background: #ef4444;
}
.foot-hint {
  margin-top: 14px;
  font-size: 12px;
  color: #9ca3af;
}
.state {
  padding: 60px 0;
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