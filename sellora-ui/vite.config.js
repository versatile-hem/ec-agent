import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The Spring Boot app (branch feature/pnl-phase1) listens on 8080. The proxy keeps the browser on one origin,
// so no CORS setup is needed. Change the target with PNL_API=http://host:port npm run dev.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: { '/api': process.env.PNL_API || 'http://localhost:8080' },
  },
})
