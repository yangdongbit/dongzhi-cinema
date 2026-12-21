import request, { type ApiResult } from '@/utils/request'

/** /api/home/feed 返回的一部热门影片 */
export interface FeedVideo {
  id: number
  title: string
  category: string
  year: number | null
  rating: number | null
  reason: string
  poster: string
}

export interface HomeFeed {
  total: number
  categories: { name: string; count: number }[]
  list: FeedVideo[]
}

/** 搜索结果里的一条线路（platform + 选集） */
export interface SearchPlatform {
  platform: string
  episodes: { name: string; url: string }[]
}

/** /api/video/search 返回的一部影片 */
export interface SearchVideo {
  source: string
  name: string
  year: string
  remarks: string
  class: string
  typeName: string
  area: string
  actor: string
  director: string
  score: string
  cover: string
  blurb: string
  platforms: SearchPlatform[]
}

export interface SearchResult {
  keyword: string
  source: string // all=主+备合并；main/backup=单源
  total: number
  mainCount: number
  backupCount: number
  pagecount: number
  list: SearchVideo[]
}

/**
 * 首页聚合数据（读库毫秒级）
 * random=true：后端每次从全库随机抽 limit 部，刷新/换一批结果都不同；
 * 分类条为全库真实统计。分类页不传 random，保持按榜单排序。
 */
export function getHomeFeed(limit = 24, random = false) {
  return request.get<ApiResult<HomeFeed>>('/java/api/home/feed', {
    params: random ? { limit, random: 1 } : { limit },
  })
}

/**
 * 按片名搜索：默认主源 + 备用源一次全返回（每条带 source 字段区分）。
 * 传 source='main'|'backup' 可单独查一个源。
 * 首次握手约 5~20 秒，60 秒缓存内秒回，超时放宽到 60s。
 */
export function searchVideos(wd: string, source?: 'main' | 'backup', page = 1, local = false) {
  const params: Record<string, string | number> = source ? { wd, source, page } : { wd, page }
  if (local) params.local = 1 // 演示/调试：强制本地兜底降级
  return request.get<ApiResult<SearchResult>>('/java/api/video/search', {
    params,
    timeout: 60000,
  })
}

/** 分类中文 ↔ 路由 key */
export const categoryKey: Record<string, string> = {
  电影: 'movie',
  电视剧: 'tv',
  动漫: 'anime',
  综艺: 'variety',
  纪录片: 'documentary',
}
export const categoryName: Record<string, string> = Object.fromEntries(
  Object.entries(categoryKey).map(([cn, key]) => [key, cn]),
)

/**
 * 点击卡片播放：按片名搜索 -> 挑一条能播的线路第一集 -> 新标签页打开后端 /player
 * 返回 false 表示没搜到可播资源（调用方提示用户）。
 */
export async function playByTitle(title: string): Promise<boolean> {
  try {
    const { data: res } = await searchVideos(title) // 一次拿主+备全源
    if (res.code !== 200 || !res.data?.list?.length) return false
    // 优先片名完全一致的，否则第一条
    const vod = res.data.list.find((v) => v.name === title) ?? res.data.list[0]
    if (!vod) return false
    const source = vod.source === 'backup' ? 'backup' : 'main'
    for (const p of vod.platforms) {
      const ep = p.episodes[0]
      if (!ep?.url?.startsWith('http')) continue
      const params = new URLSearchParams({
        url: ep.url,
        platform: p.platform,
        source,
        name: `${vod.name} ${ep.name}`,
      })
      window.open(`/java/player?${params.toString()}`, '_blank')
      return true
    }
  } catch {
    // 搜索失败
  }
  return false
}