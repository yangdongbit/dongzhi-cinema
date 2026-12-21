import request, { type ApiResult } from '@/utils/request'
import { searchVideos, type SearchVideo, type SearchPlatform } from '@/api/home'

/** /api/video/play 返回：hls=m3u8（hls.js）/ file=mp4/flv（video 直连）/ page=解析播放器 iframe */
export interface PlayUrl {
  url: string
  kind: 'hls' | 'file' | 'page'
}

/** 生成播放地址（后端按平台规则：直连 m3u8 / v2 令牌解析页） */
export function getPlayUrl(episodeUrl: string, platform: string, source: 'main' | 'backup') {
  return request.get<ApiResult<PlayUrl>>('/java/api/video/play', {
    params: { url: episodeUrl, platform, source },
    timeout: 20000,
  })
}

/** 站内 HLS 代理地址（解决上游无 CORS / 防盗链，m3u8 内分片也会继续走代理） */
export function hlsProxy(m3u8: string): string {
  return `/java/api/video/hls?url=${encodeURIComponent(m3u8)}`
}

/**
 * 解析播放器页面（后端代理到同域，可 iframe 内嵌）。
 * 与原版 playerProxyUrl 一致：buildPlayUrl 返回的 tyjxbox 地址里抽 v2 令牌，
 * 传 /player?url=v2.xxx&v=时间戳 —— 绝不能把剧集原始地址直接当 url，
 * 远端播放器解不出令牌就会 401（此前播放不了的根因）。
 */
export function playerPage(playUrl: string, name: string): string {
  try {
    const parsed = new URL(playUrl)
    if (parsed.hostname === 'tyjxbox.bfmzdx.cn') {
      const token = parsed.searchParams.get('url') ?? ''
      if (/^v2\.[A-Za-z0-9._-]+$/.test(token)) {
        const params = new URLSearchParams({ url: token })
        const v = parsed.searchParams.get('v')
        if (v && /^\d+$/.test(v)) params.set('v', v)
        params.set('name', name)
        return `/java/player?${params.toString()}`
      }
    }
  } catch {
    // 不是绝对地址就走后端兜底
  }
  return playUrl
}

/**
 * 播放成功入库：真正开播时把这部影片上报后端 /api/video/save。
 * 库里没有才插入 hot_video；已有只补海报等空字段。每次进播放页只报一次。
 * 已登录用户后端会联动记一条观看历史（带线路名/集数，重看 +1 次）。
 */
export function reportPlayed(video: SearchVideo, lineName = '', episode = ''): void {
  request
    .post('/java/api/video/save', { ...video, lineName, episode }, { timeout: 10000 })
    .catch(() => {}) // 入库失败不影响播放
}

/** 这条线路里是否有可站内直连播放的剧集（m3u8 / mp4 / flv / jsyun / jsm3u8） */
export function hasDirect(p: SearchPlatform): boolean {
  return (
    /jsm3u8|jsyun/i.test(p.platform) ||
    p.episodes.some((e) => /\.(m3u8|mp4|flv)(\?|$)/i.test(e.url.toLowerCase().split('#')[0] ?? ''))
  )
}

/**
 * 按片名找到可播的影片：一次请求拿主源 + 备用源合并结果（后端已聚合）。
 * 与冬冬视频原版 defaultPlatformIndex 一致：优先选「有直连线路的源 + 名字完全一致」，
 * 大平台解析页线路（qq/优酷等）排最后 —— 上游解析服务对代理页面会返回 401，
 * 直连 m3u8 走本站 HLS 代理才是稳定能播的链路。
 */
export async function findVideo(
  title: string,
): Promise<{ video: SearchVideo; source: 'main' | 'backup' } | null> {
  try {
    const { data: res } = await searchVideos(title) // 不传 source = 全源合并
    if (res.code !== 200 || !res.data?.list?.length) return null
    const candidates: { video: SearchVideo; source: 'main' | 'backup'; rank: number }[] = []
    for (const video of res.data.list) {
      if (!video.platforms.length) continue
      const exact = video.name === title ? 0 : 2
      const direct = video.platforms.some(hasDirect) ? 0 : 1
      const source = video.source === 'backup' ? 'backup' : 'main'
      candidates.push({ video, source, rank: exact + direct })
    }
    candidates.sort((a, b) => a.rank - b.rank)
    const best = candidates[0]
    return best ? { video: best.video, source: best.source } : null
  } catch {
    return null
  }
}

/** 挑一条默认线路：优先直连线路（jsm3u8/jsyun/m3u8/mp4），大平台解析页线路垫底 */
export function pickPlatform(video: SearchVideo): SearchPlatform | null {
  if (!video.platforms.length) return null
  const direct = video.platforms.find(hasDirect)
  return direct ?? video.platforms[0] ?? null
}

/** 线路 key -> 友好名称 */
export const platformLabel: Record<string, string> = {
  qq: '腾讯',
  qiyi: '爱奇艺',
  youku: '优酷',
  mgtv: '芒果TV',
  bilibili: 'B站',
  jsm3u8: '极速M3U8',
  jsyun: '极速云',
}

export function labelOf(platform: string, index: number): string {
  return platformLabel[platform.toLowerCase()] ?? `线路${index + 1}`
}