import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const proxy = {
  '/api/knowledge/': 'http://127.0.0.1:18478',
  '/api/studio/': process.env.FRAME_STUDIO_URL || 'http://127.0.0.1:18477',
  '/api': process.env.VIDEO_API || 'http://127.0.0.1:8080'
}
export default defineConfig({
  plugins: [vue()],
  server: { host: '127.0.0.1', proxy }, preview: {host:'127.0.0.1',proxy}
})