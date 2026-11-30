import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import path from 'node:path'

// SPA живёт по /app (NFR-ARCH-3): base обязан совпадать с backend-раздачей.
export default defineConfig({
  plugins: [react()],
  base: '/app/',
  resolve: {
    alias: {
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_API_TARGET ?? 'http://localhost:8081',
        changeOrigin: false,
      },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
  },
})
