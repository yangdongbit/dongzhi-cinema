# 冬至放映厅（JavaEE 期末项目）

Servlet + Vue3 前后端分离影视站：在线播放（HLS 代理）、Redis 三级缓存、AI 个性化推荐（LangChain4j/千问）、
监听器定时刷新、过滤器、MVC 分层、Cookie/Session。上游资源站瞬时不可用时搜索自动降级为本地片库兜底。

## 目录
- `java-backend/` 后端（Maven war，JDK21 / Tomcat10.1）
- `vue-frontend/` 前端（Vite + Vue3 + TS）
- `video.sql` MySQL dump
- `杨冬-javaEE期末考核文档.docx` 考核文档

## 运行
1. 导入 `video.sql`；配置 `java-backend/src/main/resources` 下 MySQL/Redis 连接。
2. 后端：IDEA 打开 `java-backend` 以 Maven 部署到 Tomcat（上下文 `/java_backend_war`），或 `mvn package` 后部署 war。
3. 前端：`cd vue-frontend && npm install && npm run dev`（5173，代理 `/java`→8080）。
4. Redis 启动后推荐/缓存生效；未启动自动降级不影响播放。

## 说明
- 搜索兜底演示：`/search?wd=片名&local=1`。
- AI 密钥不入库（安全），运行 AI 功能需自行配置。

## 演示视频

[docs/demo.mp4](docs/demo.mp4)（约 105 秒）：首页推荐 → 搜索（缓存秒回）→ 站内播放 → 上游故障本地兜底降级（local=1）→ GitHub 仓库。

