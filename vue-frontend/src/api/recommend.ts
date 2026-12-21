import request, { type ApiResult } from '@/utils/request'

/** 一条个性化推荐（user_recommend，影片可能尚未入库 videoId=null） */
export interface RecommendItem {
  id: number // 推荐记录 id（不感兴趣用）
  videoId: number | null // 关联 hot_video.id；还没入库为 null
  title: string
  category: string
  year: number | null
  rating: number | null
  poster: string
  reason: string // 结合观看历史的个性化理由
  batchNo: string
  sort: number
  createdAt: string
}

/** 推荐列表返回体（固定 6 条；refreshing=后台30分钟自动刷新中，nextRefreshIn=距下次刷新秒数） */
export interface RecommendListData {
  batchNo: string
  total: number
  list: RecommendItem[]
  refreshing: boolean
  nextRefreshIn: number
}

/** 我的推荐列表（最新批次；没生成过 total=0；距上次生成≥30分钟后端会自动后台刷新） */
export function getRecommend(limit = 6) {
  return request.get<ApiResult<RecommendListData>>('/java/api/recommend/list', {
    params: { limit },
  })
}

/** 轻量状态（首页轮询用，毫秒级）：批次号变化 = 后台刷新完成，该换新列表了 */
export interface RecommendStatus {
  batchNo: string
  refreshing: boolean
  nextRefreshIn: number
}

export function getRecommendStatus() {
  return request.get<ApiResult<RecommendStatus>>('/java/api/recommend/status')
}

/** 让 Agent 结合我的观看历史生成一批新推荐（调大模型，可能要几十秒） */
export function generateRecommend(count = 6) {
  return request.post<ApiResult<{ batchNo: string; saved: number; list: RecommendItem[] }>>(
    '/java/api/recommend/generate',
    { count },
    { timeout: 180000 },
  )
}

/** 不感兴趣（软删除一条推荐，之后 Agent 不会再推这部片） */
export function dislikeRecommend(id: number) {
  return request.post<ApiResult<{ deleted: number }>>('/java/api/recommend/dislike', { id })
}

/** 触发后台补海报（异步，立即返回进度；每部片要搜一次上游约 5~10 秒） */
export function refreshRecommendPosters() {
  return request.get<ApiResult<PosterStatus>>('/java/api/recommend/poster/refresh')
}

/** 补海报进度：pending=还有几条缺海报，running=后台是否正在补 */
export interface PosterStatus {
  batchNo: string
  pending: number
  running: boolean
}

export function getPosterStatus() {
  return request.get<ApiResult<PosterStatus>>('/java/api/recommend/poster/status')
}