import { defineConfig, loadEnv } from 'vite'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', 'API_PROXY_')
  const proxy = { '/api': env.API_PROXY_TARGET || 'http://127.0.0.1:8080' }
  return {
    // Discover lazy 3D dependencies before the first seat preview opens in dev.
    optimizeDeps: { include: ['three', 'three/addons/geometries/RoundedBoxGeometry.js'] },
    server: { proxy }, preview: { proxy }
  }
})
