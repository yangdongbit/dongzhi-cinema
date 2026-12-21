<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'

/** 卡片数据：兼容首页榜单（FeedVideo 映射后）与搜索结果 */
export interface VideoItem {
  name: string
  cover?: string
  remarks?: string
  year?: string
  area?: string
  score?: string
  cls?: string
}

const props = defineProps<{ video: VideoItem }>()
const router = useRouter()

const imgFailed = ref(false)
const loading = ref(false)

// 封面加载失败时换成渐变占位
function onImgError() {
  imgFailed.value = true
}

/** 点卡片：跳站内播放页（找片/选线路都在播放页里做） */
function onClick() {
  if (loading.value) return
  loading.value = true
  router.push({ path: '/play', query: { title: props.video.name } })
}
</script>

<template>
  <div class="card" :title="props.video.name" @click="onClick">
    <div class="poster">
      <img
        v-if="props.video.cover && !imgFailed"
        :src="props.video.cover"
        :alt="props.video.name"
        loading="lazy"
        referrerpolicy="no-referrer"
        @error="onImgError"
      />
      <span v-else class="placeholder">{{ props.video.name.slice(0, 1) }}</span>
      <span v-if="props.video.remarks" class="badge">{{ props.video.remarks }}</span>
      <span v-if="props.video.score && props.video.score !== '0.0'" class="score">
        {{ props.video.score }}
      </span>
      <div class="play-mask" :class="{ busy: loading }">
        <span v-if="loading" class="loading-text">找片中…</span>
        <span v-else class="play-icon">▶</span>
      </div>
    </div>
    <div class="info">
      <p class="name">{{ props.video.name }}</p>
      <p class="meta">
        <span v-if="props.video.year">{{ props.video.year }}</span>
        <span v-if="props.video.area"> · {{ props.video.area }}</span>
        <span v-if="props.video.cls"> · {{ props.video.cls }}</span>
      </p>
    </div>
  </div>
</template>

<style scoped>
.card {
  cursor: pointer;
  border-radius: 12px;
  overflow: hidden;
  background: var(--card);
  border: 1px solid var(--border);
  transition: transform 0.25s, box-shadow 0.25s;
}
.card:hover {
  transform: translateY(-6px);
  box-shadow: 0 12px 28px rgba(0, 0, 0, 0.12);
}
.poster {
  position: relative;
  aspect-ratio: 2 / 3;
  background: linear-gradient(145deg, #eef1f6, #e2e7ef);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}
.poster img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.placeholder {
  font-size: 48px;
  font-weight: 700;
  color: #b8c0cc;
}
/* 黄色小字：平时隐藏，悬停卡片才浮现完整内容（不截断，超长可滚动） */
.badge {
  position: absolute;
  top: 8px;
  left: 8px;
  right: 8px;
  max-height: calc(100% - 16px); /* 不超出海报 */
  z-index: 2; /* 盖在播放遮罩之上 */
  padding: 6px 10px;
  border-radius: 8px;
  background: rgba(0, 0, 0, 0.78);
  color: #ffd28a;
  font-size: 12px;
  line-height: 1.6;
  word-break: break-all;
  overflow-y: auto; /* 文字特别长时在框内滚动，保证全文可见 */
  opacity: 0;
  transform: translateY(-4px);
  transition: opacity 0.25s, transform 0.25s;
  pointer-events: none; /* 隐藏时不挡点击 */
  scrollbar-width: thin;
  scrollbar-color: rgba(255, 210, 138, 0.5) transparent;
}
.badge::-webkit-scrollbar {
  width: 4px;
}
.badge::-webkit-scrollbar-thumb {
  background: rgba(255, 210, 138, 0.5);
  border-radius: 2px;
}
.card:hover .badge {
  opacity: 1;
  transform: translateY(0);
  pointer-events: auto; /* 悬停时可滚动看全文；点文字仍会冒泡触发播放 */
}
.score {
  position: absolute;
  right: 8px;
  bottom: 8px;
  color: var(--accent);
  font-weight: 700;
  font-size: 15px;
  text-shadow: 0 1px 3px rgba(255, 255, 255, 0.6);
}
.play-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.25);
  opacity: 0;
  transition: 0.25s;
}
.card:hover .play-mask,
.play-mask.busy {
  opacity: 1;
}
.play-icon {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(249, 115, 22, 0.92);
  color: #fff;
  font-size: 20px;
  padding-left: 4px;
}
.loading-text {
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  background: rgba(0, 0, 0, 0.55);
  padding: 8px 16px;
  border-radius: 18px;
}
.info {
  padding: 10px 12px 12px;
}
.name {
  font-size: 15px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.meta {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>