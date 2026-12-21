import request, { type ApiResult } from '@/utils/request'

/** 一条评论（后端 VideoComment 实体结构） */
export interface Comment {
  id: number
  userId: number
  videoId: number
  content: string
  images: string[] // 相对路径 /upload/comment/xxx.jpg，展示时拼 imageUrl()
  score: number | null
  parentId: number
  replyUserId: number | null
  likeCount: number
  createdAt: string
  nickname: string
  avatar: string
  replyNickname: string | null
  liked: boolean
  replies: Comment[]
  videoTitle?: string | null // 「我的评论」接口带出的片名（影片被删时为 null）
  videoPoster?: string | null
}

export interface CommentList {
  total: number
  list: Comment[]
  videoId: number
}

/**
 * 评论配图完整地址：库里只存相对路径，图片文件在 Java 后端磁盘。
 * 走 Vite 代理 /java → Tomcat /java_backend_war/upload/comment/xxx.jpg
 */
export function imageUrl(path: string): string {
  return path.startsWith('/upload/') ? `/java${path}` : path
}

/** 评论列表：优先 videoId，没有就按片名（未入库返回空列表 videoId=0） */
export function getComments(params: { videoId?: number; title?: string }) {
  return request.get<ApiResult<CommentList>>('/java/api/comment/list', { params })
}

/** 我的全部评论（个人中心用，含回复，带片名/海报，新的在前） */
export function getMyComments() {
  return request.get<ApiResult<{ total: number; list: Comment[] }>>('/java/api/comment/mine')
}

/** 发评论/回复（parentId>0 为回复，回复不带图/评分） */
export function addComment(body: {
  videoId: number
  content: string
  images?: string[]
  score?: number | null
  parentId?: number
  replyUserId?: number | null
}) {
  return request.post<ApiResult<{ id: number }>>('/java/api/comment/add', body)
}

/** 删除本人评论（连带回复） */
export function deleteComment(id: number) {
  return request.post<ApiResult<null>>('/java/api/comment/delete', { id })
}

/** 点赞/取消赞切换，返回切换后的状态 */
export function toggleLike(id: number) {
  return request.post<ApiResult<{ liked: boolean }>>('/java/api/comment/like', { id })
}

/** 上传评论图片（multipart），返回入库用相对路径 /upload/comment/xxx.jpg */
export function uploadImage(file: File) {
  const form = new FormData()
  form.append('file', file)
  return request.post<ApiResult<{ url: string; size: number }>>('/java/api/comment/upload', form, {
    timeout: 30000,
  })
}
