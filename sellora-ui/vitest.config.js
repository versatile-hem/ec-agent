import { defineConfig } from 'vitest/config'

// Unit tests are plain functions (src/lib), so no browser is needed.
export default defineConfig({ test: { environment: 'node', include: ['src/**/*.test.js'] } })
