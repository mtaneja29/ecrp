import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  // Spring Boot serves whatever is in its static folder, so the website and the API share one address
  build: {
    outDir: '../backend/src/main/resources/static',
    emptyOutDir: true,
  },
  // `npm run dev` has its own address, so it passes API calls on to Spring Boot
  server: {
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
  },
})
