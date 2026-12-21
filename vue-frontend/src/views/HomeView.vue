<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import VideoCard, { type VideoItem } from '@/components/VideoCard.vue'
import RecommendSection from '@/components/RecommendSection.vue'
import { getHomeFeed, categoryKey, type HomeFeed } from '@/api/home'

const router = useRouter()
const keyword = ref('')

/**
 * 首页热门推荐：/api/home/feed?limit=12&random=1
 * 后端每次请求都从全库随机抽 12 部（6 列 × 2 行），刷新页面结果都不一样。
 */
const HOT_COUNT = 12
const feed = ref<HomeFeed | null>(null)
const loading = ref(true)
const loadError = ref('')

async function loadFeed() {
  loading.value = true
  loadError.value = ''
  try {
    const { data: res } = await getHomeFeed(HOT_COUNT, true)
    if (res.code === 200) feed.value = res.data
    else loadError.value = res.msg
  } catch {
    loadError.value = '连不上后端，确认 Tomcat 已启动（8080）'
  } finally {
    loading.value = false
  }
}
onMounted(loadFeed)

/** 换一批：重新请求接口，后端随机返回另外 12 部（按钮转圈防连点） */
const shuffling = ref(false)
async function shuffle() {
  if (shuffling.value) return
  shuffling.value = true
  try {
    const { data: res } = await getHomeFeed(HOT_COUNT, true)
    if (res.code === 200) feed.value = res.data
  } catch {
    /* 换一批失败保持原列表 */
  } finally {
    shuffling.value = false
  }
}

/** 榜单 -> 卡片数据（最多 12 部 = 6 列 × 2 行，多传也截断） */
const cards = computed<VideoItem[]>(() =>
  (feed.value?.list ?? []).slice(0, HOT_COUNT).map((v) => ({
    name: v.title,
    cover: v.poster || undefined,
    year: v.year ? String(v.year) : undefined,
    score: v.rating != null ? String(v.rating) : undefined,
    cls: v.category,
    remarks: v.reason || undefined,
  })),
)

/** 分类条：全部 + 接口返回的真实分类（带数量）；点分类跳分类页 */
const activeCat = ref('全部')
function onCat(name: string) {
  activeCat.value = name
  if (name === '全部') return
  const key = categoryKey[name]
  if (key) router.push(`/category/${key}`)
}

function onSearch() {
  const wd = keyword.value.trim()
  if (!wd) return
  router.push({ path: '/search', query: { wd } })
}

</script>

<template>
  <main class="home">
    <!-- 顶部大搜索 -->
    <section class="hero">
      <h1>冬至放映厅</h1>
      <p class="slogan">全网影视 · 一搜即看 · 免费无广告</p>
      <div class="search-box">
        <input
          v-model="keyword"
          type="text"
          placeholder="搜索电影、电视剧、动漫… 例如：流浪地球"
          @keyup.enter="onSearch"
        />
        <button class="btn-search" @click="onSearch">搜 索</button>
      </div>
      <div class="hot-words">
        <span>热搜：</span>
        <a
          v-for="w in (feed?.list.slice(0, 4).map((v) => v.title) ?? ['哪吒', '庆余年', '流浪地球', '鬼灭之刃'])"
          :key="w"
          href="javascript:;"
          @click="keyword = w; onSearch()"
        >
          {{ w }}
        </a>
      </div>
    </section>

    <!-- 分类 + 推荐 -->
    <section class="section">
      <div class="section-head">
        <h2>热门推荐</h2>
        <button class="shuffle" :disabled="shuffling" @click="shuffle">
          {{ shuffling ? '换一批中…' : '换一批' }}
        </button>
        <div class="cats">
          <button class="cat" :class="{ on: activeCat === '全部' }" @click="onCat('全部')">
            全部 {{ feed?.total ?? '' }}
          </button>
          <button
            v-for="c in feed?.categories ?? []"
            :key="c.name"
            class="cat"
            :class="{ on: activeCat === c.name }"
            @click="onCat(c.name)"
          >
            {{ c.name }} {{ c.count }}
          </button>
        </div>
      </div>

      <div v-if="loading" class="state">榜单加载中…</div>
      <div v-else-if="loadError" class="state">
        {{ loadError }}
        <button class="retry" @click="loadFeed">重试</button>
      </div>
      <div v-else-if="!cards.length" class="state">
        榜单还没生成，先去后端跑一次 /api/agent/hot/refresh
      </div>
      <div v-else class="grid">
        <VideoCard v-for="v in cards" :key="v.name" :video="v" />
      </div>
    </section>

    <!-- 为你推荐：登录后展示，Agent 按观看历史生成，每 30 分钟自动换新 -->
    <RecommendSection />
  </main>
</template>

<style scoped>
.home {
  max-width: 1200px;
  margin: 0 auto;
  padding: 0 20px 60px;
}
.hero {
  padding: 64px 0 48px;
  text-align: center;
  background:
    radial-gradient(600px 260px at 50% 0%, rgba(249, 115, 22, 0.1), transparent);
}
.hero h1 {
  font-size: 44px;
  font-weight: 800;
  letter-spacing: 4px;
  background: linear-gradient(90deg, #24292f, #f97316);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.slogan {
  margin-top: 8px;
  color: var(--text-2);
  font-size: 15px;
  letter-spacing: 2px;
}
.search-box {
  margin: 28px auto 0;
  max-width: 640px;
  display: flex;
  border: 2px solid var(--accent);
  border-radius: 28px;
  overflow: hidden;
  background: var(--bg-soft);
}
.search-box input {
  flex: 1;
  border: none;
  outline: none;
  background: transparent;
  color: var(--text);
  padding: 14px 22px;
  font-size: 15px;
}
.search-box input::placeholder {
  color: #9ca3af;
}
.btn-search {
  border: none;
  padding: 0 34px;
  background: linear-gradient(90deg, var(--accent), var(--accent-2));
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 4px;
}
.btn-search:hover {
  filter: brightness(1.1);
}
.hot-words {
  margin-top: 14px;
  font-size: 13px;
  color: var(--text-2);
}
.hot-words a {
  margin: 0 6px;
  color: var(--text-2);
}
.hot-words a:hover {
  color: var(--accent-2);
}
.section {
  margin-top: 12px;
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
.cats {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
/* 「换一批」：橙色胶囊按钮，与分类标签同款但更醒目 */
.shuffle {
  margin-right: auto; /* 紧跟标题，分类标签仍靠右 */
  padding: 6px 18px;
  border-radius: 16px;
  border: 1px solid var(--accent);
  background: rgba(249, 115, 22, 0.08);
  color: var(--accent);
  font-size: 13px;
  font-weight: 600;
  transition: 0.2s;
}
.shuffle:hover:not(:disabled) {
  background: var(--accent);
  color: #fff;
  box-shadow: 0 2px 10px rgba(249, 115, 22, 0.35);
}
.shuffle:disabled {
  opacity: 0.6;
  cursor: wait;
}
.cat {
  padding: 5px 16px;
  border-radius: 16px;
  border: 1px solid var(--border);
  background: transparent;
  color: var(--text-2);
  font-size: 13px;
  transition: 0.2s;
}
.cat:hover {
  color: var(--text);
}
.cat.on {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
  font-weight: 600;
}
.grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 18px;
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
  .hero h1 {
    font-size: 32px;
  }
}
@media (max-width: 480px) {
  .grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
.tip {
  margin-top: 16px;
  font-size: 12px;
  color: #9ca3af;
}
.state {
  padding: 70px 0;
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
</style>
