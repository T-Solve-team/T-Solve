/// <reference types="vitest/config" />
import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import { msw } from 'msw/vite';
import { defineConfig } from 'vite';

// Build, dev server and test runner share this one config (guideline 11).
export default defineConfig({
  plugins: [
    react(),
    // Mock mode: serves MSW's worker script (/mockServiceWorker.js) from node_modules on the dev server, so
    // it is never committed and always matches the installed msw version. Dev server only.
    { ...msw({ mode: 'worker-only' }), apply: 'serve' },
  ],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    port: 5173,
    // The app is opened at <site name>.localhost:5173; the Host of the page decides the Workspace (AC-011.1).
    allowedHosts: ['.localhost'],
    // Real-backend mode: /api is forwarded to the local Spring Boot app, so the session cookie is same-origin.
    // changeOrigin stays false: the backend must see <site name>.localhost, not localhost:8080.
    proxy: { '/api': { target: 'http://localhost:8080', changeOrigin: false } },
  },
  build: {
    // The antd chunk is ~800 kB (~260 kB gzipped) and cached as one file; see decision FE-29.
    chunkSizeWarningLimit: 1000,
    rolldownOptions: {
      output: {
        // Libraries in their own chunks: they change rarely, so browsers keep them cached across deploys.
        codeSplitting: {
          groups: [
            {
              name: 'react',
              test: /node_modules[\\/](react|react-dom|react-router|scheduler)[\\/]/,
              priority: 3,
            },
            {
              name: 'antd',
              test: /node_modules[\\/](antd|@ant-design|@rc-component|rc-[^\\/]+)[\\/]/,
              priority: 2,
            },
            { name: 'vendor', test: /node_modules/, priority: 1 },
          ],
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    // Vitest empties every style sheet. A test that reads one (jsdom has no layout) imports it with ?raw.
    css: { include: [/\.css\?raw$/] },
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'html', 'json-summary'],
      reportsDirectory: './coverage',
      // An explicit include also counts source files that no test imports (Vitest 5).
      include: ['src/**/*.{ts,tsx}'],
      exclude: [
        '**/*.{test,spec}.{ts,tsx}',
        '**/__tests__/**',
        'src/test/**',
        'src/shared/api/generated/**',
        '**/*.d.ts',
        'src/main.tsx',
      ],
    },
    // Tests never depend on a developer's .env.local: mock mode is off unless a test switches it on (vi.stubEnv).
    env: { VITE_API_MOCKING: 'false', VITE_BASE_DOMAIN: 'tsolve.io.vn' },
    // Page tests render antd tables in jsdom and take 2–5 s each; 5 s (the default) fails on a busy laptop. Under
    // full-suite load the longest flows took over 15 s (BUG-310, BUG-375 – BUG-380), so 30 s, with the 5 s waits of
    // src/test/setup.ts.
    testTimeout: 30_000,
    // Under parallel load, importing every feature's MSW handlers in the global beforeAll
    // can exceed the 10 s default and skip the entire test file (BUG-105).
    hookTimeout: 30_000,
    // Half the CPU cores run test files at once (default: all). With every core busy, a page's first render could
    // pass its 5 s findBy wait (BUG-004); fewer parallel files keep each render fast without longer timeouts.
    maxWorkers: '50%',
  },
});
