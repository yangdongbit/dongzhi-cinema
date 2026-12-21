import type { VideoItem } from '@/components/VideoCard.vue'

/** 影片占位数据（之后换成后端 /video/api/search 真实数据） */
export interface Movie extends VideoItem {
  /** 分类：电影 / 电视剧 / 动漫 / 综艺 / 纪录片 */
  cat: string
}

export const videos: Movie[] = [
  { name: '流浪地球3', remarks: '预告', year: '2027', area: '大陆', cls: '科幻', score: '9.2', cat: '电影' },
  { name: '庆余年 第三季', remarks: '更新至12集', year: '2026', area: '大陆', cls: '古装', score: '8.6', cat: '电视剧' },
  { name: '哪吒之魔童闹海', remarks: 'HD', year: '2025', area: '大陆', cls: '动画', score: '9.0', cat: '电影' },
  { name: '沙丘3', remarks: 'HD', year: '2026', area: '美国', cls: '科幻', score: '8.4', cat: '电影' },
  { name: '狂飙2', remarks: '更新至20集', year: '2026', area: '大陆', cls: '犯罪', score: '8.1', cat: '电视剧' },
  { name: '鬼灭之刃 无限城篇', remarks: 'HD', year: '2025', area: '日本', cls: '动漫', score: '9.1', cat: '动漫' },
  { name: '唐人街探案4', remarks: 'HD', year: '2026', area: '大陆', cls: '喜剧', score: '7.8', cat: '电影' },
  { name: '奥本海默', remarks: '4K', year: '2023', area: '美国', cls: '传记', score: '8.9', cat: '电影' },
  { name: '长安三万里', remarks: 'HD', year: '2023', area: '大陆', cls: '动画', score: '8.3', cat: '电影' },
  { name: '周处除三害', remarks: 'HD', year: '2024', area: '台湾', cls: '动作', score: '8.1', cat: '电影' },
  { name: '蜘蛛侠：超越宇宙', remarks: '预告', year: '2027', area: '美国', cls: '动画', score: '9.3', cat: '动漫' },
  { name: '繁花', remarks: '全30集', year: '2024', area: '大陆', cls: '剧情', score: '8.7', cat: '电视剧' },
]

/** 分类 key ↔ 中文名（路由 /category/movie 等） */
export const categoryMap: Record<string, string> = {
  movie: '电影',
  tv: '电视剧',
  anime: '动漫',
  variety: '综艺',
  documentary: '纪录片',
}
