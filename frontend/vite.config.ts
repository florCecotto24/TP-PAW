/// <reference types="vitest" />
import type { IncomingMessage } from 'node:http';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { bootstrapIconsSubset } from './build/bootstrapIconsSubset';

/** Context path of the WAR, the same on Pampero and on the local server: one build serves both. */
const WAR_CONTEXT = '/paw-2026a-08';

function normalizeBase(path: string): string {
  const trimmed = path.trim();
  if (!trimmed || trimmed === '/') {
    return '/';
  }
  return trimmed.endsWith('/') ? trimmed : `${trimmed}/`;
}

/** Base of the bundle: `/` in tests and in development, `/paw-2026a-08/` in a build, or `VITE_BASE` when it is set. */
function resolveBase(mode: string): string {
  if (mode === 'test') {
    return '/';
  }
  if (process.env.VITE_BASE) {
    return normalizeBase(process.env.VITE_BASE);
  }
  if (mode === 'development') {
    return '/';
  }
  return normalizeBase(WAR_CONTEXT);
}

/** Vite dev: do not proxy the SPA shell or HMR to the API backend. */
function bypassLocalDevProxy(req: IncomingMessage): string | undefined {
  const url = req.url ?? '';
  const accept = req.headers.accept ?? '';
  if (accept.includes('text/html')) {
    return url;
  }
  if (
    url.includes('/@vite/') ||
    url.includes('/@react-refresh') ||
    url.includes('/@id/') ||
    url.includes('/src/') ||
    url.includes('/node_modules/')
  ) {
    return url;
  }
  if (/\.(tsx?|jsx?|css|map|svg|png|jpe?g|gif|webp|ico|woff2?)(\?|$)/i.test(url)) {
    return url;
  }
  return undefined;
}

// Static build: the WAR plugin copies `dist` to the root of the WAR.
export default defineConfig(({ mode }) => ({
  plugins: [react(), bootstrapIconsSubset(fileURLToPath(new URL('./src', import.meta.url)))],
  base: resolveBase(mode),
  build: {
    outDir: 'dist',
    assetsDir: 'public',
    // Images are files with a hash, cached for good, never base64 inside the bundle.
    assetsInlineLimit: 0,
    minify: 'esbuild',
    rollupOptions: {
      output: {
        entryFileNames: 'public/[name].[hash].js',
        chunkFileNames: 'public/[name].[hash].js',
        assetFileNames: 'public/[name].[hash][extname]',
      },
    },
  },
  server: {
    proxy: {
      '/api': {
        target: `http://localhost:8080${WAR_CONTEXT}`,
        changeOrigin: true,
      },
      [`${WAR_CONTEXT}/api`]: {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      [WAR_CONTEXT]: {
        target: 'http://localhost:8080',
        changeOrigin: true,
        bypass: bypassLocalDevProxy,
      },
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
}));
