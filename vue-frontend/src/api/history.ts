import request, { type ApiResult } from '@/utils/request'

/** 一条观看历史（watch_history JOIN hot_video） */
export interface HistoryItem {
  id: number // 历史记录 id（删除用）
  videoId: number
  title: string
  category: string
  poster: string
  year: number | null
  rating: number | null
  lineName: string // 最近观看线路
  episode: string // 最近观看集数（电影为空）
  watchCount: number
  lastWatchedAt: string
  createdAt: string
}

/** 我的最近观看（需登录，未登录 code=401） */
export function getHistory(limit = 50) {
  return request.get<ApiResult<{ total: number; list: HistoryItem[] }>>('/java/api/history/list', {
    params: { limit },
  })
}

/** 软删除一条历史 */
export function deleteHistory(id: number) {
  return request.post<ApiResult<{ deleted: number }>>('/java/api/history/delete', { id })
}

/** 清空我的全部历史（软删除） */
export function clearHistory() {
  return request.post<ApiResult<{ deleted: number }>>('/java/api/history/delete', { all: true })
}