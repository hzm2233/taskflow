import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
    plugins: [vue()],
    server: {
        port: 5174, // 固定使用 5174，避免与其它项目的 Vite 冲突
        strictPort: true, // 端口被占用时直接报错，而不是悄悄换端口
        proxy: {
            '/api': {
                target: 'http://localhost:8081', // task-admin 管理 API（IDE 中当前端口为 8081）
                changeOrigin: true
            }
        }
    },
    build: {
        outDir: 'dist',
        sourcemap: false
    }
})
