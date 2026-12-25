import { defineConfig } from 'vite'

// A relative base works at a project Pages URL and on a private subpath.
export default defineConfig({
  base: './',
  server: { port: 5173, strictPort: true, fs: { allow: ['.', '../server/learning','../curriculum', '../activities/study-actions.json'] } },
  preview: { port: 4173, strictPort: true },
  build: {
    target: 'es2022',
    sourcemap: false,
    assetsInlineLimit: 1024,
    license: { fileName: 'vendor-licenses.txt' },
  },
})
