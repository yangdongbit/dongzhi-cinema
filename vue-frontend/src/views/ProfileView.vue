<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { userStore } from '@/stores/user'
import { getHistory, deleteHistory, clearHistory, type HistoryItem } from '@/api/history'
import { getMyComments, deleteComment, imageUrl, type Comment } from '@/api/comment'

const router = useRouter()

const loading = ref(true)
const error = ref('')
const list = ref<HistoryItem[]>([])
const clearing = ref(false)

const loggedIn = computed(() => !!userStore.user)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const { data: res } = await getHistory()
    if (res.code === 401) {
      list.value = []
      return
    }
    if (res.code !== 200) {
      error.value = res.msg || '加载观看历史失败'
      return
    }
    list.value = res.data?.list ?? []
  } catch {
    error.value = '加载观看历史失败，请重试'
  } finally {
    loading.value = false
  }
}

/** 软删除一条（后端 is_deleted=1，重看会自动复活） */
async function remove(item: HistoryItem) {
  try {
    const { data: res } = await deleteHistory(item.id)
    if (res.code === 200) {
      list.value = list.value.filter((h) => h.id !== item.id)
    } else {
      error.value = res.msg || '删除失败'
    }
  } catch {
    error.value = '删除失败，请重试'
  }
}

async function clearAll() {
  if (clearing.value || !list.value.length) return
  if (!window.confirm('确定清空全部观看历史吗？')) return
  clearing.value = true
  try {
    const { data: res } = await clearHistory()
    if (res.code === 200) list.value = []
    else error.value = res.msg || '清空失败'
  } catch {
    error.value = '清空失败，请重试'
  } finally {
    clearing.value = false
  }
}

/* ---------------- Tab 切换：最近观看 / 我的评论 ---------------- */
const activeTab = ref<'history' | 'comments'>('history')

/* ---------------- 我的评论 ---------------- */
const myComments = ref<Comment[]>([])
const commentsLoading = ref(false)
const commentsError = ref('')
const deletingId = ref(0)
const previewSrc = ref('') // 点击配图放大预览

async function loadComments() {
  commentsLoading.value = true
  commentsError.value = ''
  try {
    const { data: res } = await getMyComments()
    if (res.code !== 200) {
      commentsError.value = res.msg || '加载我的评论失败'
      return
    }
    myComments.value = res.data?.list ?? []
  } catch {
    commentsError.value = '加载我的评论失败，请重试'
  } finally {
    commentsLoading.value = false
  }
}

/** 删除我的评论：后端连带回复、点赞记录一起删，配图文件也从服务器磁盘删除 */
async function removeComment(c: Comment) {
  if (deletingId.value) return
  const tip = c.parentId
    ? '确定删除这条回复吗？'
    : '确定删除这条评论吗？下面的回复和配图会一起删除。'
  if (!window.confirm(tip)) return
  deletingId.value = c.id
  try {
    const { data: res } = await deleteComment(c.id)
    if (res.code === 200) {
      // 一级评论删除时，它的回复也一并从列表移除
      myComments.value = myComments.value.filter((x) => x.id !== c.id && x.parentId !== c.id)
    } else {
      commentsError.value = res.msg || '删除失败'
    }
  } catch {
    commentsError.value = '删除失败，请重试'
  } finally {
    deletingId.value = 0
  }
}

/** 点片名/海报 → 回到那部片的播放页 */
function gotoVideo(c: Comment) {
  if (c.videoTitle) router.push({ path: '/play', query: { title: c.videoTitle } })
}

/** 点过的赞数 + 是评论还是回复的标签 */
function kindText(c: Comment): string {
  return c.parentId ? '回复' : '评论'
}

/** 点历史卡片 → 播放页继续看 */
function replay(item: HistoryItem) {
  router.push({ path: '/play', query: { title: item.title } })
}

/** 最近观看时间的友好显示 */
function timeText(s: string): string {
  const t = new Date(s.replace(' ', 'T')).getTime()
  if (Number.isNaN(t)) return s
  const diff = Date.now() - t
  const min = Math.floor(diff / 60000)
  if (min < 1) return '刚刚'
  if (min < 60) return `${min} 分钟前`
  const hour = Math.floor(min / 60)
  if (hour < 24) return `${hour} 小时前`
  const day = Math.floor(hour / 24)
  if (day < 7) return `${day} 天前`
  return s.slice(0, 10)
}

onMounted(async () => {
  if (!userStore.loaded) await userStore.fetchUser()
  if (userStore.user) await Promise.all([load(), loadComments()])
  else loading.value = false
})
</script>

<template>
  <div class="profile-page">
    <h1 class="page-title">个人中心</h1>

    <!-- 未登录 -->
    <div v-if="!loggedIn" class="state-box">
      <p>登录后即可查看你的观看历史</p>
      <button class="btn" @click="router.push('/login')">去登录</button>
    </div>

    <template v-else>
      <!-- 用户信息条 -->
      <div class="user-bar">
        <img v-if="userStore.user?.avatar" class="avatar" :src="userStore.user.avatar" alt="" referrerpolicy="no-referrer" />
        <div class="user-meta">
          <p class="nickname">{{ userStore.user?.nickname }}</p>
          <p class="sub">共观看 {{ list.length }} 部影片 · {{ myComments.length }} 条评论</p>
        </div>
        <button v-if="activeTab === 'history' && list.length" class="btn ghost" :disabled="clearing" @click="clearAll">
          {{ clearing ? '清空中…' : '清空历史' }}
        </button>
      </div>

      <!-- Tab 切换栏 -->
      <div class="tabs" role="tablist">
        <button
          class="tab"
          :class="{ active: activeTab === 'history' }"
          role="tab"
          @click="activeTab = 'history'"
        >
          最近观看 <span class="tab-count">{{ list.length }}</span>
        </button>
        <button
          class="tab"
          :class="{ active: activeTab === 'comments' }"
          role="tab"
          @click="activeTab = 'comments'"
        >
          我的评论 <span class="tab-count">{{ myComments.length }}</span>
        </button>
      </div>

      <!-- 最近观看（个性化推荐已移到首页「为你推荐」） -->
      <template v-if="activeTab === 'history'">

      <div v-if="loading" class="state-box">
        <div class="spinner"></div>
        <p>加载中…</p>
      </div>

      <div v-else-if="error" class="state-box">
        <p class="err-text">{{ error }}</p>
        <button class="btn" @click="load">重试</button>
      </div>

      <div v-else-if="!list.length" class="state-box">
        <p>还没有观看记录，去首页挑一部片吧</p>
        <button class="btn" @click="router.push('/')">去首页</button>
      </div>

      <ul v-else class="history-list">
        <li v-for="item in list" :key="item.id" class="history-item">
          <div class="poster-wrap" @click="replay(item)">
            <img v-if="item.poster" class="poster" :src="item.poster" :alt="item.title" loading="lazy" referrerpolicy="no-referrer" />
            <div v-else class="poster placeholder">{{ item.title.slice(0, 2) }}</div>
            <span v-if="item.episode" class="ep-badge">看到 {{ item.episode }}</span>
          </div>
          <div class="info">
            <p class="title" @click="replay(item)">{{ item.title }}</p>
            <p class="meta">
              <span class="cat">{{ item.category }}</span>
              <span v-if="item.year"> · {{ item.year }}</span>
              <span v-if="item.rating"> · {{ item.rating }} 分</span>
            </p>
            <p class="meta">看过 {{ item.watchCount }} 次 · {{ timeText(item.lastWatchedAt) }}</p>
            <p v-if="item.lineName" class="meta">线路：{{ item.lineName }}</p>
            <div class="actions">
              <button class="btn small" @click="replay(item)">继续观看</button>
              <button class="btn small ghost" @click="remove(item)">删除</button>
            </div>
          </div>
        </li>
      </ul>
      </template>

      <!-- 我的评论 -->
      <template v-if="activeTab === 'comments'">
      <div v-if="commentsLoading" class="state-box">
        <div class="spinner"></div>
        <p>加载中…</p>
      </div>

      <div v-else-if="commentsError" class="state-box">
        <p class="err-text">{{ commentsError }}</p>
        <button class="btn" @click="loadComments">重试</button>
      </div>

      <div v-else-if="!myComments.length" class="state-box">
        <p>还没有发过评论，去播放页聊聊你看过的片吧</p>
      </div>

      <ul v-else class="comment-list">
        <li v-for="c in myComments" :key="c.id" class="comment-item">
          <!-- 影片海报（点击回到播放页；影片被删库时占位） -->
          <div class="c-poster-wrap" @click="gotoVideo(c)">
            <img v-if="c.videoPoster" class="c-poster" :src="c.videoPoster" alt="" loading="lazy" referrerpolicy="no-referrer" />
            <div v-else class="c-poster placeholder">{{ (c.videoTitle || '影').slice(0, 2) }}</div>
          </div>

          <div class="c-body">
            <p class="c-video" @click="gotoVideo(c)">
              {{ c.videoTitle || '影片已下架' }}
              <span class="c-kind" :class="{ reply: c.parentId }">{{ kindText(c) }}</span>
              <span v-if="c.score != null" class="c-score">{{ c.score }} 分</span>
            </p>
            <p class="c-content">
              <span v-if="c.replyNickname" class="c-reply-to">回复 @{{ c.replyNickname }}：</span>{{ c.content }}
            </p>
            <!-- 配图缩略图（点击放大） -->
            <div v-if="c.images?.length" class="c-images">
              <img
                v-for="(p, i) in c.images"
                :key="i"
                class="c-img"
                :src="imageUrl(p)"
                alt="评论配图"
                loading="lazy"
                @click="previewSrc = imageUrl(p)"
              />
            </div>
            <p class="c-meta">{{ timeText(c.createdAt) }} · {{ c.likeCount }} 人点赞</p>
          </div>

          <button class="btn small ghost c-del" :disabled="deletingId === c.id" @click="removeComment(c)">
            {{ deletingId === c.id ? '删除中…' : '删除' }}
          </button>
        </li>
      </ul>
      </template>

      <!-- 配图放大预览 -->
      <div v-if="previewSrc" class="img-preview" @click="previewSrc = ''">
        <img :src="previewSrc" alt="预览" />
      </div>
    </template>
  </div>
</template>

<style scoped>
.profile-page {
  max-width: 1100px;
  margin: 0 auto;
  padding: 24px 20px 60px;
}
.page-title {
  font-size: 26px;
  font-weight: 700;
  color: var(--text);
  margin-bottom: 20px;
}

/* 用户信息条 */
.user-bar {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 16px 18px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--card);
}
.avatar {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  object-fit: cover;
}
.nickname {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-1);
}
.sub {
  font-size: 13px;
  color: var(--text-2);
  margin-top: 2px;
}
.user-bar .btn {
  margin-left: auto;
}

/* Tab 切换栏 */
.tabs {
  display: flex;
  gap: 8px;
  margin: 22px 0 16px;
  border-bottom: 1px solid var(--border);
}
.tab {
  position: relative;
  padding: 10px 18px;
  border: none;
  background: transparent;
  font-size: 15px;
  font-weight: 500;
  color: var(--text-2);
  cursor: pointer;
  transition: color 0.15s;
}
.tab:hover {
  color: var(--accent);
}
.tab.active {
  color: var(--accent);
  font-weight: 600;
}
.tab.active::after {
  content: '';
  position: absolute;
  left: 12px;
  right: 12px;
  bottom: -1px;
  height: 3px;
  border-radius: 3px 3px 0 0;
  background: var(--accent);
}
.tab-count {
  display: inline-block;
  margin-left: 4px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  background: rgba(148, 163, 184, 0.15);
  color: var(--text-2);
}
.tab.active .tab-count {
  background: rgba(249, 115, 22, 0.12);
  color: var(--accent);
}
/* 状态盒 */
.state-box {
  padding: 60px 20px;
  text-align: center;
  color: var(--text-2);
}
.state-box p {
  margin: 10px 0;
}
.err-text {
  color: #ef4444;
}
.spinner {
  width: 34px;
  height: 34px;
  margin: 0 auto 6px;
  border: 3px solid rgba(249, 115, 22, 0.2);
  border-top-color: var(--accent);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 按钮 */
.btn {
  padding: 8px 22px;
  border: none;
  border-radius: 8px;
  background: var(--accent);
  color: #fff;
  font-size: 14px;
  cursor: pointer;
}
.btn.ghost {
  background: transparent;
  color: var(--text-2);
  border: 1px solid var(--border);
}
.btn.ghost:hover {
  color: #ef4444;
  border-color: #ef4444;
}
.btn.small {
  padding: 5px 14px;
  font-size: 13px;
}
.btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* 历史列表 */
.history-list {
  list-style: none;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
}
.history-item {
  display: flex;
  gap: 14px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--card);
  transition: 0.15s;
}
.history-item:hover {
  border-color: var(--accent);
}
.poster-wrap {
  position: relative;
  width: 96px;
  flex-shrink: 0;
  cursor: pointer;
}
.poster {
  width: 96px;
  aspect-ratio: 2 / 3;
  border-radius: 8px;
  object-fit: cover;
  display: block;
}
.poster.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(249, 115, 22, 0.08);
  color: var(--accent);
  font-size: 20px;
  font-weight: 700;
}
.ep-badge {
  position: absolute;
  left: 4px;
  right: 4px;
  bottom: 4px;
  padding: 2px 4px;
  border-radius: 6px;
  background: rgba(0, 0, 0, 0.65);
  color: #fff;
  font-size: 11px;
  text-align: center;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.info {
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.title:hover {
  color: var(--accent);
}
.meta {
  font-size: 12px;
  color: var(--text-2);
  margin-top: 4px;
}
.cat {
  color: var(--accent);
}
.actions {
  margin-top: auto;
  padding-top: 8px;
  display: flex;
  gap: 8px;
}

/* 我的评论列表 */
.comment-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.comment-item {
  display: flex;
  gap: 14px;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--card);
  transition: 0.15s;
}
.comment-item:hover {
  border-color: var(--accent);
}
.c-poster-wrap {
  width: 64px;
  flex-shrink: 0;
  cursor: pointer;
}
.c-poster {
  width: 64px;
  aspect-ratio: 2 / 3;
  border-radius: 8px;
  object-fit: cover;
  display: block;
}
.c-poster.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(249, 115, 22, 0.08);
  color: var(--accent);
  font-size: 16px;
  font-weight: 700;
}
.c-body {
  min-width: 0;
  flex: 1;
}
.c-video {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-1);
  cursor: pointer;
}
.c-video:hover {
  color: var(--accent);
}
.c-kind {
  display: inline-block;
  margin-left: 8px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  background: rgba(249, 115, 22, 0.12);
  color: var(--accent);
}
.c-kind.reply {
  background: rgba(59, 130, 246, 0.12);
  color: #3b82f6;
}
.c-score {
  margin-left: 8px;
  font-size: 12px;
  color: #f59e0b;
}
.c-content {
  margin-top: 6px;
  font-size: 14px;
  color: var(--text);
  line-height: 1.6;
  word-break: break-word;
}
.c-reply-to {
  color: #3b82f6;
}
.c-images {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}
.c-img {
  width: 72px;
  height: 72px;
  border-radius: 8px;
  object-fit: cover;
  cursor: zoom-in;
  border: 1px solid var(--border);
}
.c-meta {
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-2);
}
.c-del {
  align-self: flex-start;
  flex-shrink: 0;
}

/* 配图放大预览遮罩 */
.img-preview {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.75);
  cursor: zoom-out;
}
.img-preview img {
  max-width: 90vw;
  max-height: 90vh;
  border-radius: 8px;
}
</style>