<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Hls from 'hls.js'
import type { SearchVideo, SearchPlatform } from '@/api/home'
import { findVideo, pickPlatform, getPlayUrl, hlsProxy, playerPage, labelOf } from '@/api/play'
import CommentSection from '@/components/CommentSection.vue'
import request, { type ApiResult } from '@/utils/request'

const route = useRoute()
const router = useRouter()

const title = computed(() => String(route.query.title ?? '').trim())

/* ---------- 状态 ---------- */
const loading = ref(true) // 找片中
const error = ref('')
const video = ref<SearchVideo | null>(null)
const source = ref<'main' | 'backup'>('main')
const platformIdx = ref(0)
const episodeIdx = ref(0)

const playKind = ref<'hls' | 'file' | 'page' | ''>('') // 当前播放方式
const playSrc = ref('') // hls: 代理后的 m3u8；file: 直连文件；page: iframe 地址
const resolving = ref(false) // 切换线路/选集时生成地址中
const playError = ref('')

const videoEl = ref<HTMLVideoElement | null>(null)
let hls: Hls | null = null

const platforms = computed<SearchPlatform[]>(() => video.value?.platforms ?? [])
const currentPlatform = computed(() => platforms.value[platformIdx.value] ?? null)
const episodes = computed(() => currentPlatform.value?.episodes ?? [])
const currentEpisodeName = computed(() => episodes.value[episodeIdx.value]?.name ?? '')

/* ---------- 找片 ---------- */
async function loadVideo() {
  loading.value = true
  error.value = ''
  reported = false // 换片重进播放页时允许再报一次
  hotVideoId.value = 0
  destroyHls()
  playKind.value = ''
  playSrc.value = ''
  video.value = null

  if (!title.value) {
    error.value = '缺少片名参数'
    loading.value = false
    return
  }
  const found = await findVideo(title.value)
  if (!found) {
    error.value = `没找到「${title.value}」的可播资源，换个关键词试试`
    loading.value = false
    return
  }
  video.value = found.video
  source.value = found.source
  const preferred = pickPlatform(found.video)
  platformIdx.value = preferred ? found.video.platforms.indexOf(preferred) : 0
  episodeIdx.value = 0
  loading.value = false
  await resolveAndPlay()
}

/* ---------- 生成播放地址并播放 ---------- */
const failedPlatforms = new Set<number>() // 本次会话里已确认播不了的线路
let iframeTimer: number | undefined // page 线路超时兜底
let playSeq = 0 // 播放序号：防止上一条线路迟到的失败回调误伤新线路

async function resolveAndPlay() {
  const p = currentPlatform.value
  const ep = episodes.value[episodeIdx.value]
  if (!p || !ep) return
  resolving.value = true
  playError.value = ''
  clearTimeout(iframeTimer)
  const seq = ++playSeq
  try {
    const { data: res } = await getPlayUrl(ep.url, p.platform, source.value)
    if (res.code !== 200 || !res.data?.url) {
      playError.value = res.msg || '生成播放地址失败，换条线路试试'
      return
    }
    pageAlive = false
    if (res.data.kind === 'hls') {
      playKind.value = 'hls'
      playSrc.value = hlsProxy(res.data.url)
      // 等 DOM 里 video 渲染出来再挂载
      await new Promise((r) => setTimeout(r, 0))
      if (seq === playSeq) mountHls(playSrc.value, seq)
    } else if (res.data.kind === 'file') {
      // mp4/flv 直连文件：video 标签直接播（与冬冬视频 startDirect 一致）
      destroyHls()
      playKind.value = 'file'
      playSrc.value = res.data.url
      await new Promise((r) => setTimeout(r, 0))
      const el = videoEl.value
      if (el) {
        el.src = playSrc.value
        el.play().catch(() => {})
      }
    } else {
      destroyHls()
      playKind.value = 'page'
      playSrc.value = playerPage(res.data.url, `${video.value?.name ?? title.value} ${ep.name}`)
      // 上游解析页可能 401/黑屏且无法跨域感知：20 秒没收到播放器的“开播”消息就自动换线路
      iframeTimer = window.setTimeout(() => {
        if (seq === playSeq && playKind.value === 'page' && !pageAlive) {
          onPlayFail('解析线路无响应')
        }
      }, 20000)
    }
  } catch {
    playError.value = '生成播放地址失败，请重试或换线路'
  } finally {
    resolving.value = false
  }
}

/* ---------- 播放成功才入库（每次进播放页只报一次） ---------- */
let reported = false
const hotVideoId = ref(0) // hot_video 表 id（评论区用；开播入库后拿到）
async function onPlayStarted() {
  if (reported || !video.value) return
  reported = true
  // 带上当前线路名和集数：后端入库 + 已登录用户联动记观看历史
  const p = currentPlatform.value
  const epName = episodes.value.length > 1 ? currentEpisodeName.value : '' // 电影不记集数
  try {
    const { data: res } = await request.post<ApiResult<{ videoId: number | null }>>(
      '/java/api/video/save',
      { ...video.value, lineName: p ? labelOf(p.platform, platformIdx.value) : '', episode: epName },
      { timeout: 10000 },
    )
    if (res.code === 200 && res.data?.videoId) hotVideoId.value = res.data.videoId
  } catch {
    // 入库失败不影响播放
  }
}

/* ---------- 失败自动换线路 ---------- */
let pageAlive = false // 收到 iframe 内播放器的开播消息

function onPlayFail(reason: string, seq?: number) {
  if (seq !== undefined && seq !== playSeq) return // 迟到的旧线路回调，忽略
  failedPlatforms.add(platformIdx.value)
  const next = platforms.value.findIndex((_, i) => i !== platformIdx.value && !failedPlatforms.has(i))
  if (next >= 0) {
    playError.value = ''
    platformIdx.value = next
    episodeIdx.value = 0
    resolveAndPlay()
  } else {
    playError.value = `${reason}：所有线路都试过了，请稍后重试`
  }
}

// iframe 里的播放页开播/失败后会 postMessage 通知父页面（VideoPlayerServlet 注入）
function onPlayerMessage(e: MessageEvent) {
  if (!e.data) return
  if (e.data.type === 'dd-player-alive') {
    pageAlive = true
    clearTimeout(iframeTimer)
    onPlayStarted() // 解析播放器真正开播了
  } else if (e.data.type === 'dd-player-dead' && playKind.value === 'page' && !pageAlive) {
    clearTimeout(iframeTimer)
    onPlayFail('解析线路返回失败（上游 401）')
  }
}

/* ---------- hls.js 挂载 ---------- */
function destroyHls() {
  if (hls) {
    hls.destroy()
    hls = null
  }
  // 切到 iframe 播放时把 video 停掉并清 src，避免后台还在出声
  const el = videoEl.value
  if (el) {
    el.pause()
    el.removeAttribute('src')
    el.load()
  }
}

function mountHls(src: string, seq: number) {
  destroyHls()
  const el = videoEl.value
  if (!el) return
  if (el.canPlayType('application/vnd.apple.mpegurl')) {
    // Safari 原生 HLS
    el.src = src
    el.play().catch(() => {})
    return
  }
  if (Hls.isSupported()) {
    const instance = new Hls({ maxBufferLength: 30 })
    hls = instance
    let recovered = false
    instance.loadSource(src)
    instance.attachMedia(el)
    instance.on(Hls.Events.MANIFEST_PARSED, () => el.play().catch(() => {}))
    instance.on(Hls.Events.ERROR, (_e, data) => {
      if (!data.fatal) return
      // 网络错误先自动重试一次（与冬冬视频一致）
      if (data.type === Hls.ErrorTypes.NETWORK_ERROR && !recovered) {
        recovered = true
        instance.startLoad()
        return
      }
      destroyHls()
      onPlayFail('这条线路播放失败', seq)
    })
  } else {
    playError.value = '当前浏览器不支持 HLS 播放'
  }
}

/* ---------- 切换线路 / 选集 ---------- */
function switchPlatform(i: number) {
  if (i === platformIdx.value || resolving.value) return
  failedPlatforms.delete(i) // 手动选线视为重试
  platformIdx.value = i
  episodeIdx.value = 0
  resolveAndPlay()
}

function retryPlay() {
  failedPlatforms.clear()
  resolveAndPlay()
}

function switchEpisode(i: number) {
  if (i === episodeIdx.value || resolving.value) return
  episodeIdx.value = i
  resolveAndPlay()
}

// 从搜索页带过来的 title 变化时重新找片（同页跳转）
watch(title, (t) => {
  if (t) loadVideo()
})

onMounted(() => {
  window.addEventListener('message', onPlayerMessage)
  loadVideo()
})
onBeforeUnmount(() => {
  window.removeEventListener('message', onPlayerMessage)
  clearTimeout(iframeTimer)
  destroyHls()
})
</script>

<template>
  <div class="play-page">
    <!-- 找片中 -->
    <div v-if="loading" class="state-box">
      <div class="spinner"></div>
      <p>正在找「{{ title }}」的资源…</p>
      <p class="hint">首次搜索需要 5~20 秒完成授权，请耐心等待</p>
    </div>

    <!-- 找片失败 -->
    <div v-else-if="error" class="state-box">
      <p class="err-text">{{ error }}</p>
      <div class="btn-row">
        <button class="btn" @click="loadVideo">重试</button>
        <button class="btn ghost" @click="router.push('/')">回首页</button>
      </div>
    </div>

    <template v-else-if="video">
      <!-- 标题栏 -->
      <div class="head">
        <h1 class="v-name">{{ video.name }}</h1>
        <span v-if="currentEpisodeName && episodes.length > 1" class="ep-name">{{ currentEpisodeName }}</span>
        <RouterLink class="back" to="/">← 返回首页</RouterLink>
      </div>

      <!-- 播放器（黑色区域） -->
      <div class="player">
        <div v-if="resolving" class="player-mask">
          <div class="spinner"></div>
          <p>正在生成播放地址…</p>
        </div>
        <div v-else-if="playError" class="player-mask">
          <p class="err-text">{{ playError }}</p>
          <button class="btn" @click="retryPlay">重试</button>
        </div>
        <video
          v-show="(playKind === 'hls' || playKind === 'file') && !resolving"
          ref="videoEl"
          controls
          autoplay
          playsinline
          @playing="onPlayStarted"
          @error="playKind === 'file' && onPlayFail('文件线路失效')"
        ></video>
        <iframe
          v-if="playKind === 'page' && !resolving"
          :src="playSrc"
          allowfullscreen
          allow="autoplay; fullscreen; encrypted-media"
          referrerpolicy="no-referrer"
        ></iframe>
      </div>

      <!-- 线路切换 -->
      <div v-if="platforms.length > 1" class="section">
        <h3>播放线路</h3>
        <div class="chips">
          <button
            v-for="(p, i) in platforms"
            :key="p.platform + i"
            class="chip"
            :class="{ active: i === platformIdx }"
            :disabled="resolving"
            @click="switchPlatform(i)"
          >
            {{ labelOf(p.platform, i) }}
          </button>
        </div>
      </div>

      <!-- 选集 -->
      <div v-if="episodes.length > 1" class="section">
        <h3>选集 <span class="count">共 {{ episodes.length }} 集</span></h3>
        <div class="chips episodes">
          <button
            v-for="(ep, i) in episodes"
            :key="i"
            class="chip"
            :class="{ active: i === episodeIdx }"
            :disabled="resolving"
            @click="switchEpisode(i)"
          >
            {{ ep.name }}
          </button>
        </div>
      </div>

      <!-- 影片信息 -->
      <div class="section detail">
        <img
          v-if="video.cover"
          class="cover"
          :src="video.cover"
          :alt="video.name"
          referrerpolicy="no-referrer"
        />
        <div class="meta">
          <p class="line1">
            <span v-if="video.score && video.score !== '0.0'" class="score">{{ video.score }} 分</span>
            <span v-if="video.year">{{ video.year }}</span>
            <span v-if="video.area"> · {{ video.area }}</span>
            <span v-if="video.class"> · {{ video.class }}</span>
            <span v-if="video.remarks" class="tag">{{ video.remarks }}</span>
          </p>
          <p v-if="video.director" class="line2">导演：{{ video.director }}</p>
          <p v-if="video.actor" class="line2">主演：{{ video.actor }}</p>
          <p v-if="video.blurb" class="blurb">{{ video.blurb }}</p>
        </div>
      </div>

      <!-- 评论区（发评论/配图/评分/回复/点赞，图片存 Java 后端） -->
      <CommentSection :video-id="hotVideoId" :title="video.name" />
    </template>
  </div>
</template>

<style scoped>
.play-page {
  max-width: 1100px;
  margin: 0 auto;
  padding: 24px 20px 60px;
}

/* 状态盒 */
.state-box {
  padding: 90px 20px;
  text-align: center;
  color: var(--text-2);
}
.state-box p {
  margin: 10px 0;
}
.hint {
  font-size: 13px;
}
.err-text {
  color: #ef4444;
}
.btn-row {
  display: flex;
  gap: 12px;
  justify-content: center;
  margin-top: 16px;
}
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

/* 加载圈 */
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

/* 标题栏 */
.head {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 14px;
}
.v-name {
  font-size: 22px;
  font-weight: 700;
}
.ep-name {
  color: var(--accent);
  font-weight: 600;
}
.back {
  margin-left: auto;
  font-size: 13px;
  color: var(--text-2);
  text-decoration: none;
}
.back:hover {
  color: var(--accent);
}

/* 播放器 */
.player {
  position: relative;
  aspect-ratio: 16 / 9;
  background: #000;
  border-radius: 12px;
  overflow: hidden;
}
.player video,
.player iframe {
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
}
.player-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #cbd5e1;
  background: #000;
  z-index: 2;
}

/* 区块 */
.section {
  margin-top: 22px;
}
.section h3 {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}
.count {
  font-size: 12px;
  font-weight: 400;
  color: var(--text-2);
}
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.chip {
  padding: 7px 16px;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: var(--card);
  color: var(--text-1);
  font-size: 13px;
  cursor: pointer;
  transition: 0.15s;
}
.chip:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}
.chip.active {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
  font-weight: 600;
}
.chip:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.episodes .chip {
  min-width: 52px;
  text-align: center;
}

/* 详情 */
.detail {
  display: flex;
  gap: 18px;
}
.cover {
  width: 130px;
  border-radius: 10px;
  object-fit: cover;
  flex-shrink: 0;
  align-self: flex-start;
}
.meta {
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.8;
}
.line1 {
  font-size: 14px;
  color: var(--text-1);
}
.score {
  color: var(--accent);
  font-weight: 700;
  margin-right: 10px;
}
.tag {
  margin-left: 10px;
  padding: 1px 8px;
  border-radius: 6px;
  background: rgba(249, 115, 22, 0.1);
  color: var(--accent);
  font-size: 12px;
}
.blurb {
  margin-top: 6px;
}
@media (max-width: 640px) {
  .cover {
    display: none;
  }
  .v-name {
    font-size: 18px;
  }
}
</style>