import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    vueDevTools(),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    proxy: {
      // Java 后端（Tomcat 8080，应用上下文 /java_backend_war，以 IDEA 部署配置为准）
      '/java': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/java/, '/java_backend_war'),
        // 告诉后端浏览器侧的真实前缀（/player 内置页里拼 HLS 代理绝对路径用）
        headers: { 'X-Forwarded-Prefix': '/java' },
      },
      // 影视资源 Python 接口（8000），搜索/播放用
      '/video': {
        target: 'http://localhost:8000',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/video/, ''),
      },
    },
  },
})
