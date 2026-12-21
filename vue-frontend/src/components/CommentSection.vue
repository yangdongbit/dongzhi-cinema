<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { userStore } from '@/stores/user'
import {
  getComments,
  addComment,
  deleteComment,
  toggleLike,
  uploadImage,
  imageUrl,
  type Comment,
} from '@/api/comment'

/**
 * 电影评论区（播放页下方）：
 * - 游客可看评论树；登录后可发评论（配图最多 9 张 + 可选评分）、回复、点赞、删自己的
 * - 图片先传后端 /api/comment/upload（文件存后端磁盘），拿到相对路径再随评论入库
 * - videoId=0 表示影片还没入库（没人播过）：展示空态，发第一条评论时后端要求先开播入库
 */
const props = defineProps<{ videoId: number; title: string }>()

const loading = ref(false)
const total = ref(0)
const comments = ref<Comment[]>([])
const realVideoId = ref(0)

const me = computed(() => userStore.user)

/* ---------- 拉列表 ---------- */
async function load() {
  loading.value = true
  try {
    const params = props.videoId > 0 ? { videoId: props.videoId } : { title: props.title }
    const { data: res } = await getComments(params)
    if (res.code === 200 && res.data) {
      comments.value = res.data.list ?? []
      total.value = res.data.total ?? 0
      realVideoId.value = res.data.videoId ?? 0
    }
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.videoId, props.title],
  () => load(),
  { immediate: true },
)

/* ---------- 发评论 ---------- */
const draft = ref('')
const score = ref(0) // 0 = 不评分；1~5 星，入库时 ×2 映射成 0~10 分
const uploading = ref(false)
const posting = ref(false)
const msg = ref('')
const pendingImages = ref<{ url: string; preview: string }[]>([])
const fileInput = ref<HTMLInputElement | null>(null)

function setScore(n: number) {
  score.value = score.value === n ? 0 : n // 再点一次取消评分
}

async function pickImages(e: Event) {
  const input = e.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (!files.length) return
  msg.value = ''
  const room = 9 - pendingImages.value.length
  if (files.length > room) msg.value = `最多 9 张图，已忽略多选的 ${files.length - room} 张`
  uploading.value = true
  try {
    for (const f of files.slice(0, room)) {
      if (f.size > 5 * 1024 * 1024) {
        msg.value = `「${f.name}」超过 5MB，已跳过`
        continue
      }
      const { data: res } = await uploadImage(f)
      if (res.code === 200 && res.data?.url) {
        pendingImages.value.push({ url: res.data.url, preview: imageUrl(res.data.url) })
      } else {
        msg.value = res.msg || '图片上传失败'
      }
    }
  } finally {
    uploading.value = false
  }
}

function removeImage(i: number) {
  pendingImages.value.splice(i, 1)
}

async function post() {
  msg.value = ''
  if (!draft.value.trim()) {
    msg.value = '写点什么再发吧'
    return
  }
  if (!realVideoId.value) {
    msg.value = '这部片还没入库，等视频开播后再来评论'
    return
  }
  posting.value = true
  try {
    const { data: res } = await addComment({
      videoId: realVideoId.value,
      content: draft.value.trim(),
      images: pendingImages.value.map((p) => p.url),
      score: score.value > 0 ? score.value * 2 : null, // 5 星 → 10 分制
    })
    if (res.code === 200) {
      draft.value = ''
      score.value = 0
      pendingImages.value = []
      await load()
    } else {
      msg.value = res.msg || '发表失败'
    }
  } finally {
    posting.value = false
  }
}

/* ---------- 回复 ---------- */
const replyTo = ref<Comment | null>(null) // 当前正在回复的评论
const replyDraft = ref('')
const replyPosting = ref(false)

function openReply(c: Comment) {
  replyTo.value = replyTo.value?.id === c.id ? null : c
  replyDraft.value = ''
}

async function postReply(rootId: number) {
  const target = replyTo.value
  if (!target || !replyDraft.value.trim()) return
  replyPosting.value = true
  try {
    const { data: res } = await addComment({
      videoId: realVideoId.value,
      content: replyDraft.value.trim(),
      parentId: rootId,
      replyUserId: target.userId,
    })
    if (res.code === 200) {
      replyTo.value = null
      replyDraft.value = ''
      await load()
    } else {
      msg.value = res.msg || '回复失败'
    }
  } finally {
    replyPosting.value = false
  }
}

/* ---------- 点赞 / 删除 ---------- */
async function like(c: Comment) {
  if (!me.value) {
    msg.value = '登录后才能点赞'
    return
  }
  const { data: res } = await toggleLike(c.id)
  if (res.code === 200 && res.data) {
    c.liked = res.data.liked
    c.likeCount += res.data.liked ? 1 : -1
    if (c.likeCount < 0) c.likeCount = 0
  }
}

async function remove(c: Comment) {
  if (!confirm('删除这条评论？它的回复也会一起删除')) return
  const { data: res } = await deleteComment(c.id)
  if (res.code === 200) {
    await load()
  } else {
    msg.value = res.msg || '删除失败'
  }
}

/* ---------- 大图预览 ---------- */
const previewUrl = ref('')

function stars(s: number | null): string {
  if (!s) return ''
  return '★'.repeat(Math.round(s / 2)) + '☆'.repeat(5 - Math.round(s / 2))
}
</script>

<template>
  <div class="comment-section">
    <h3 class="sec-title">
      评论 <span class="count">{{ total }}</span>
    </h3>

    <!-- 发表框 -->
    <div v-if="me" class="post-box">
      <img class="avatar" :src="me.avatar" :alt="me.nickname" referrerpolicy="no-referrer" />
      <div class="post-main">
        <textarea
          v-model="draft"
          class="input"
          rows="3"
          maxlength="1000"
          placeholder="聊聊这部片怎么样…（最多 1000 字）"
        ></textarea>

        <!-- 待发送图片预览 -->
        <div v-if="pendingImages.length" class="img-row">
          <div v-for="(p, i) in pendingImages" :key="p.url" class="img-thumb">
            <img :src="p.preview" alt="配图" />
            <button class="img-del" title="移除" @click="removeImage(i)">×</button>
          </div>
        </div>

        <div class="post-bar">
          <div class="stars" title="点击星星评分（可不评）">
            <span
              v-for="n in 5"
              :key="n"
              class="star"
              :class="{ on: n <= score }"
              @click="setScore(n)"
              >★</span
            >
            <span v-if="score" class="star-num">{{ score * 2 }} 分</span>
          </div>
          <input
            ref="fileInput"
            type="file"
            accept="image/jpeg,image/png,image/gif,image/webp"
            multiple
            hidden
            @change="pickImages"
          />
          <button class="tool-btn" :disabled="uploading || pendingImages.length >= 9" @click="fileInput?.click()">
            {{ uploading ? '上传中…' : `图片 ${pendingImages.length}/9` }}
          </button>
          <button class="send" :disabled="posting || uploading" @click="post">
            {{ posting ? '发表中…' : '发表评论' }}
          </button>
        </div>
      </div>
    </div>
    <p v-else class="login-tip">登录后可以发评论、配图和点赞</p>

    <p v-if="msg" class="msg">{{ msg }}</p>

    <!-- 列表 -->
    <div v-if="loading" class="empty">评论加载中…</div>
    <div v-else-if="!comments.length" class="empty">还没有评论，来抢沙发～</div>

    <div v-for="c in comments" v-else :key="c.id" class="c-item">
      <img class="avatar" :src="c.avatar" :alt="c.nickname" referrerpolicy="no-referrer" />
      <div class="c-main">
        <p class="c-head">
          <span class="nick">{{ c.nickname }}</span>
          <span v-if="c.score" class="c-stars" :title="`${c.score} 分`">{{ stars(c.score) }} {{ c.score }}</span>
          <span class="time">{{ c.createdAt }}</span>
        </p>
        <p class="c-content">{{ c.content }}</p>
        <div v-if="c.images?.length" class="img-row">
          <img
            v-for="p in c.images"
            :key="p"
            class="c-img"
            :src="imageUrl(p)"
            alt="评论配图"
            loading="lazy"
            @click="previewUrl = imageUrl(p)"
          />
        </div>
        <p class="c-actions">
          <button class="act" :class="{ liked: c.liked }" @click="like(c)">
            {{ c.liked ? '♥' : '♡' }} {{ c.likeCount || '' }}
          </button>
          <button v-if="me" class="act" @click="openReply(c)">
            {{ replyTo?.id === c.id ? '取消回复' : '回复' }}
          </button>
          <button v-if="me && me.id === c.userId" class="act danger" @click="remove(c)">删除</button>
        </p>

        <!-- 回复列表 -->
        <div v-if="c.replies?.length" class="replies">
          <div v-for="r in c.replies" :key="r.id" class="r-item">
            <img class="avatar small" :src="r.avatar" :alt="r.nickname" referrerpolicy="no-referrer" />
            <div class="c-main">
              <p class="c-head">
                <span class="nick">{{ r.nickname }}</span>
                <template v-if="r.replyNickname && r.replyUserId !== c.userId">
                  <span class="reply-tag">回复</span><span class="nick">@{{ r.replyNickname }}</span>
                </template>
                <span class="time">{{ r.createdAt }}</span>
              </p>
              <p class="c-content">{{ r.content }}</p>
              <p class="c-actions">
                <button class="act" :class="{ liked: r.liked }" @click="like(r)">
                  {{ r.liked ? '♥' : '♡' }} {{ r.likeCount || '' }}
                </button>
                <button v-if="me" class="act" @click="openReply(r)">
                  {{ replyTo?.id === r.id ? '取消回复' : '回复' }}
                </button>
                <button v-if="me && me.id === r.userId" class="act danger" @click="remove(r)">删除</button>
              </p>
            </div>
          </div>
        </div>

        <!-- 回复输入框（挂在一级评论下） -->
        <div v-if="replyTo && (replyTo.id === c.id || replyTo.parentId === c.id)" class="reply-box">
          <textarea
            v-model="replyDraft"
            class="input"
            rows="2"
            maxlength="1000"
            :placeholder="`回复 @${replyTo.nickname}…`"
          ></textarea>
          <div class="post-bar">
            <button class="send" :disabled="replyPosting || !replyDraft.trim()" @click="postReply(c.id)">
              {{ replyPosting ? '回复中…' : '回复' }}
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- 大图预览 -->
    <div v-if="previewUrl" class="preview-mask" @click="previewUrl = ''">
      <img :src="previewUrl" alt="预览" />
    </div>
  </div>
</template>

<style scoped>
.comment-section {
  margin-top: 28px;
}
.sec-title {
  font-size: 18px;
  font-weight: 700;
  margin-bottom: 14px;
}
.count {
  font-size: 13px;
  color: var(--text-2);
  font-weight: 400;
  margin-left: 6px;
}

/* 发表框 */
.post-box {
  display: flex;
  gap: 12px;
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: 12px;
  padding: 14px;
}
.avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  object-fit: cover;
  flex-shrink: 0;
}
.avatar.small {
  width: 28px;
  height: 28px;
}
.post-main {
  flex: 1;
  min-width: 0;
}
.input {
  width: 100%;
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 10px 12px;
  font: inherit;
  font-size: 14px;
  resize: vertical;
  background: var(--bg);
  color: var(--text);
}
.input:focus {
  outline: none;
  border-color: var(--accent);
}
.post-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
}
.stars {
  display: flex;
  align-items: center;
  gap: 2px;
}
.star {
  font-size: 20px;
  color: #d1d5db;
  cursor: pointer;
  transition: color 0.15s, transform 0.15s;
}
.star:hover {
  transform: scale(1.2);
}
.star.on {
  color: var(--accent);
}
.star-num {
  font-size: 13px;
  color: var(--accent);
  margin-left: 6px;
}
.tool-btn {
  border: 1px solid var(--border);
  background: var(--bg);
  color: var(--text-2);
  border-radius: 999px;
  padding: 6px 14px;
  font-size: 13px;
}
.tool-btn:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}
.tool-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.send {
  margin-left: auto;
  border: none;
  background: var(--accent);
  color: #fff;
  border-radius: 999px;
  padding: 8px 22px;
  font-size: 14px;
  font-weight: 600;
}
.send:hover:not(:disabled) {
  background: var(--accent-2);
}
.send:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.login-tip,
.msg {
  font-size: 13px;
  color: var(--text-2);
  margin: 8px 2px;
}
.msg {
  color: var(--accent);
}

/* 图片 */
.img-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.img-thumb {
  position: relative;
}
.img-thumb img {
  width: 72px;
  height: 72px;
  object-fit: cover;
  border-radius: 8px;
  border: 1px solid var(--border);
}
.img-del {
  position: absolute;
  top: -6px;
  right: -6px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  border: none;
  background: rgba(0, 0, 0, 0.65);
  color: #fff;
  font-size: 13px;
  line-height: 1;
}
.c-img {
  width: 108px;
  height: 108px;
  object-fit: cover;
  border-radius: 8px;
  border: 1px solid var(--border);
  cursor: zoom-in;
}

/* 评论列表 */
.empty {
  padding: 30px 0;
  text-align: center;
  color: var(--text-2);
  font-size: 14px;
}
.c-item {
  display: flex;
  gap: 12px;
  padding: 16px 4px;
  border-top: 1px solid var(--border);
}
.c-main {
  flex: 1;
  min-width: 0;
}
.c-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.nick {
  font-size: 14px;
  font-weight: 600;
}
.c-stars {
  color: var(--accent);
  font-size: 13px;
}
.time {
  font-size: 12px;
  color: var(--text-2);
}
.c-content {
  margin-top: 6px;
  font-size: 14px;
  white-space: pre-wrap;
  word-break: break-word;
}
.c-actions {
  display: flex;
  gap: 14px;
  margin-top: 8px;
}
.act {
  border: none;
  background: none;
  padding: 0;
  font-size: 13px;
  color: var(--text-2);
}
.act:hover {
  color: var(--accent);
}
.act.liked {
  color: #ef4444;
}
.act.danger:hover {
  color: #ef4444;
}

/* 回复 */
.replies {
  margin-top: 12px;
  background: var(--bg);
  border-radius: 10px;
  padding: 4px 12px;
}
.r-item {
  display: flex;
  gap: 10px;
  padding: 10px 0;
}
.r-item + .r-item {
  border-top: 1px solid var(--border);
}
.reply-tag {
  font-size: 12px;
  color: var(--text-2);
}
.reply-box {
  margin-top: 12px;
}

/* 大图预览 */
.preview-mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.8);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 100;
  cursor: zoom-out;
}
.preview-mask img {
  max-width: 92vw;
  max-height: 92vh;
  border-radius: 8px;
}
</style>
