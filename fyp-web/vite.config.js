import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    port: 5173,
    proxy: {
      // 所有 /api 请求转发到网关
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    rollupOptions: {
      output: {
        // 第三方库单独拆包，避免全部打进入口 chunk；页面懒加载结构保持不变
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          // 兼容 Windows 下的反斜杠路径
          const modulePath = id.replace(/\\/g, '/')
          if (modulePath.includes('node_modules/echarts/') || modulePath.includes('node_modules/zrender/')) {
            return 'echarts'
          }
          if (modulePath.includes('node_modules/element-plus/') || modulePath.includes('node_modules/@element-plus/')) {
            return 'element-plus'
          }
          if (
            modulePath.includes('node_modules/vue/') ||
            modulePath.includes('node_modules/vue-router/') ||
            modulePath.includes('node_modules/vue-demi/') ||
            modulePath.includes('node_modules/pinia/') ||
            modulePath.includes('node_modules/@vue/')
          ) {
            return 'vue-vendor'
          }
        }
      }
    }
  }
})
