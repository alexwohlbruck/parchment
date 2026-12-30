import { createHash } from 'node:crypto'
import path from 'path'
import vue from '@vitejs/plugin-vue'
import { defineConfig, searchForWorkspaceRoot, type Plugin } from 'vite'
import svgLoader from 'vite-svg-loader'
import { VitePWA } from 'vite-plugin-pwa'
import { readFileSync } from 'fs'
import { createRequire } from 'module'
import { SPLASH_BG, appleSplashLinks } from './scripts/splash-screens.mjs'

const pkg = JSON.parse(readFileSync('./package.json', 'utf-8'))

/**
 * Ship the chunk MapLibre's worker imports, under a content-hashed name.
 *
 * `maplibre-strategy.ts` pulls the worker in with `?url`, which copies the file
 * verbatim and hands back its URL. Verbatim means its own
 * `import ... from './maplibre-gl-shared.mjs'` is left exactly as written, and
 * Rollup never sees it, so that sibling is never emitted. The dev server gets
 * away with it because `optimizeDeps.exclude` serves MapLibre straight from
 * `node_modules`, where the two files already sit side by side — a production
 * build has only the worker.
 *
 * The failure is silent and total: the import 404s (or, behind an SPA fallback,
 * comes back as `index.html`), the worker dies before it can report anything,
 * and every source stays pending forever. No tiles are ever requested, no error
 * is raised, and the map renders blank.
 *
 * The sibling gets a hash in its name, and the worker's import is rewritten to
 * match. An unhashed name broke the 0.13.0 release: the service worker had
 * precached the previous MapLibre build's `maplibre-gl-shared.mjs`, so a
 * returning browser paired the new (hashed) worker with the old shared chunk,
 * whose minified exports no longer lined up, and the map came up blank. With
 * both names hashed, a worker can only ever load the chunk it was built with.
 */
function maplibreWorkerChunk(): Plugin {
  return {
    name: 'maplibre-worker-shared-chunk',
    apply: 'build',
    generateBundle(_options, bundle) {
      const require = createRequire(import.meta.url)
      const source = readFileSync(require.resolve('maplibre-gl/dist/maplibre-gl-shared.mjs'), 'utf-8')
      // Builds from 6.19 on bundle the worker whole and leave the shared chunk empty: nothing to pin.
      if (!source.trim()) return
      const hash = createHash('sha256').update(source).digest('hex').slice(0, 10)
      const name = `maplibre-gl-shared-${hash}.mjs`
      this.emitFile({ type: 'asset', fileName: `assets/${name}`, source })
      let rewritten = 0
      for (const file of Object.values(bundle)) {
        if (file.type !== 'asset' || !/maplibre-gl-worker[^/]*\.mjs$/.test(file.fileName)) continue
        const text = typeof file.source === 'string' ? file.source : new TextDecoder().decode(file.source)
        const next = text.replaceAll('./maplibre-gl-shared.mjs', `./${name}`)
        if (next !== text) rewritten++
        file.source = next
      }
      // A worker that still imports the old name would fail exactly as above,
      // so a build that can't find it to rewrite is a broken build.
      if (!rewritten) this.error('maplibre-worker-shared-chunk: no MapLibre worker importing ./maplibre-gl-shared.mjs was found to rewrite')
    },
  }
}

/**
 * Name the browser tab after the preview it belongs to.
 *
 * Every branch preview (scripts/preview.sh) serves the same app on its own
 * port, so a row of open tabs is otherwise indistinguishable. The label — the
 * branch's pull request title, or the branch name — is put first, because that
 * is the part still readable once tabs shrink. Unset outside previews, where
 * the title in index.html stands.
 */
function previewTitle(): Plugin {
  const label = process.env.VITE_PREVIEW_LABEL?.trim()
  if (!label) return { name: 'preview-title' }
  const escaped = label.replace(/[&<>]/g, (c) => `&#${c.charCodeAt(0)};`)
  return {
    name: 'preview-title',
    transformIndexHtml: (html) =>
      html.replace(/<title>.*?<\/title>/, `<title>${escaped} · Parchment</title>`),
  }
}

/** iOS ignores the manifest's splash, so link a launch image per screen size. */
function appleLaunchImages(): Plugin {
  return {
    name: 'apple-launch-images',
    transformIndexHtml: (html) => html.replace('<!-- apple-splash -->', appleSplashLinks()),
  }
}

const IDENTITY_KEYS = ['parchment-identity-seed', 'parchment-device-id']
const IDENTITY_PATH = '/__preview-identity'
const PREVIEW_SLOTS = 8 // scripts/preview.sh MAX_SLOT; slot n is served on the base web port + n

/**
 * Keep one sign-in across every branch preview.
 *
 * Each preview is its own origin, so its localStorage starts without the
 * wrapped identity seed. The base (PREVIEW_IDENTITY_SHARE) holds the latest
 * one for same-host frames: a preview (PREVIEW_IDENTITY_SOURCE) without a seed
 * takes it and reloads, and one that gains a seed hands it back, so a key
 * entered on a preview outlives that preview.
 */
function previewIdentity(): Plugin {
  const keys = JSON.stringify(IDENTITY_KEYS)
  const source = process.env.PREVIEW_IDENTITY_SOURCE?.trim()
  const share = process.env.PREVIEW_IDENTITY_SHARE === '1'

  const sharePage = `<!doctype html><script>
const keys = ${keys}
const basePort = Number(location.port)
const previewOrigins = Array.from({ length: ${PREVIEW_SLOTS} }, (_, i) =>
  location.protocol + '//' + location.hostname + ':' + (basePort + i + 1))
addEventListener('message', (e) => {
  if (!basePort || !previewOrigins.includes(e.origin)) return
  if (e.data?.type === 'push') keys.forEach((k) => localStorage.setItem(k, e.data.identity[k]))
  if (e.data?.type === 'pull') {
    const identity = Object.fromEntries(keys.map((k) => [k, localStorage.getItem(k)]))
    e.source.postMessage({ type: 'identity', identity }, e.origin)
  }
})
</script>`

  const syncScript = `(() => {
  const keys = ${keys}, source = ${JSON.stringify(source)}
  const read = () => Object.fromEntries(keys.map((k) => [k, localStorage.getItem(k)]))
  const complete = (identity) => keys.every((k) => identity?.[k])
  let shared = localStorage.getItem(keys[0])
  const frame = document.createElement('iframe')
  frame.hidden = true
  frame.src = source + '${IDENTITY_PATH}'
  const post = (message) => frame.contentWindow.postMessage(message, source)
  addEventListener('message', (e) => {
    if (e.origin !== source || e.data?.type !== 'identity') return
    if (!complete(e.data.identity) || localStorage.getItem(keys[0])) return
    keys.forEach((k) => localStorage.setItem(k, e.data.identity[k]))
    location.reload()
  })
  frame.onload = () => {
    if (!shared) post({ type: 'pull' })
    setInterval(() => {
      const identity = read()
      if (!complete(identity) || identity[keys[0]] === shared) return
      shared = identity[keys[0]]
      post({ type: 'push', identity })
    }, 2000)
  }
  document.documentElement.append(frame)
})()`

  return {
    name: 'preview-identity',
    apply: 'serve',
    configureServer(server) {
      if (!share) return
      server.middlewares.use(IDENTITY_PATH, (_req, res) => {
        res.setHeader('Content-Type', 'text/html')
        res.end(sharePage)
      })
    },
    transformIndexHtml: () =>
      source ? [{ tag: 'script', children: syncScript, injectTo: 'head-prepend' }] : [],
  }
}

export default defineConfig({
  define: {
    __APP_VERSION__: JSON.stringify(pkg.version),
    // Interprets messages instead of compiling them with `new Function`, which the CSP forbids.
    __INTLIFY_JIT_COMPILATION__: true,
  },
  plugins: [
    vue(),
    svgLoader({
      defaultImport: 'url', // Import as URL by default
    }),
    maplibreWorkerChunk(),
    previewTitle(),
    appleLaunchImages(),
    previewIdentity(),
    // Offline-capable PWA. Custom worker (src/service-worker.ts) precaches only the app
    // shell — the full dist is ~24MB across 1600+ files, mostly lazy chunks
    // that runtime caching picks up as they're used. Registration happens in
    // src/lib/platform/pwa.ts (production builds only).
    VitePWA({
      strategies: 'injectManifest',
      srcDir: 'src',
      filename: 'service-worker.ts',
      registerType: 'autoUpdate',
      injectRegister: false,
      manifest: {
        name: 'Parchment',
        short_name: 'Parchment',
        description: 'Maps, places, directions, and transit',
        id: '/',
        start_url: '/',
        scope: '/',
        display: 'standalone',
        background_color: SPLASH_BG,
        theme_color: SPLASH_BG,
        icons: [
          { src: '/icons/pwa-192.png', sizes: '192x192', type: 'image/png' },
          { src: '/icons/pwa-512.png', sizes: '512x512', type: 'image/png' },
          {
            src: '/icons/maskable-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable',
          },
        ],
      },
      injectManifest: {
        globPatterns: [
          'index.html',
          'assets/index-*.{js,css}',
          'assets/maplibre-gl-*.mjs',
          'favicon.svg',
          'parchment.svg',
          'icons/*.png',
          // what3words word list and grid (lib/whatfreewords), so three-word
          // addresses resolve offline from the first launch.
          'assets/whatfreewords-*',
          // Search and directions in saved areas run here; with no connection
          // it can only come from the precache.
          'assets/offline-engine.worker-*.js',
          // A stop's departures board, which saved areas answer offline.
          'assets/TransitWidget-*.js',
          'assets/ServiceAlerts*.js',
        ],
        // The single entry chunk is ~8MB; the default 2MB cap would silently
        // drop it from the precache and break offline startup.
        maximumFileSizeToCacheInBytes: 12 * 1024 * 1024,
      },
    }),
  ],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
      '@server': path.resolve(__dirname, '../server/src'),
      // Server code shared with the client (coordinate-query) imports it; the
      // web image and CI install only web/node_modules, so resolve it here.
      pluscodes: path.resolve(__dirname, 'node_modules/pluscodes'),
    },
  },
  optimizeDeps: {
    include: [
      '@morev/vue-transitions',
      'three',
      'three/examples/jsm/loaders/DRACOLoader.js',
      '3d-tiles-renderer/three',
      '3d-tiles-renderer/plugins',
    ],
    // MapLibre 6 is ESM-only and loads its worker as a real URL rather than a
    // blob — `new Worker(new URL('./maplibre-gl-worker.mjs', import.meta.url))`.
    // Pre-bundling rewrites that module into `.vite/deps/`, where the worker
    // file does not exist, so the request comes back empty and the map never
    // starts: "Loading Worker ... blocked because of a disallowed MIME type".
    // Excluding it serves the package's own ESM straight from node_modules, so
    // the worker URL resolves next to the module that asks for it.
    // ImmersiveMap finds its workers, wasm and assets the same way.
    exclude: ['maplibre-gl', '@artembobkin/immersive-map'],
  },
  server: {
    // Keep worker and module imports on the page origin, as in the published app.
    proxy: {
      '/engines/ressel/': {
        target: process.env.VITE_SERVER_ORIGIN || 'http://localhost:5000',
        changeOrigin: true,
      },
    },
    port: parseInt(process.env.VITE_PORT || '5173'),
    // Branch previews (scripts/preview.sh) are reached through `tailscale
    // serve`, which terminates TLS on a tailnet hostname and proxies here.
    // Vite rejects Host headers it wasn't told about, so the preview passes
    // the hostname it publishes under.
    allowedHosts: process.env.VITE_ALLOWED_HOSTS?.split(',').filter(Boolean),
    // Modules imported from ../server/src are served automatically, but the
    // what3words data files there are fetched by URL, which the default allow
    // list (this workspace) refuses. Builds emit them as assets instead.
    fs: {
      allow: [
        searchForWorkspaceRoot(process.cwd()),
        path.resolve(__dirname, '../server/src/lib/whatfreewords'),
      ],
    },
    // Behind that proxy the HMR client would otherwise dial this origin port
    // directly — which isn't reachable from a phone. Point it at the public
    // origin the page was actually loaded from.
    hmr: process.env.VITE_PUBLIC_HOST
      ? {
          protocol: process.env.VITE_PUBLIC_PROTOCOL === 'https' ? 'wss' : 'ws',
          host: process.env.VITE_PUBLIC_HOST,
          clientPort: parseInt(process.env.VITE_PUBLIC_PORT || '443'),
        }
      : undefined,
  },
  // `vite preview` of a build, for the landing page's embed frames on
  // localhost: the API's CORS answers map.parchment.app, not a local port, so
  // the embed's live showcases plan through this same-origin path instead
  // (src/embed/showcase/live-plan.ts).
  preview: {
    proxy: {
      '/__api': {
        target: 'https://api.parchment.app',
        changeOrigin: true,
        rewrite: (p: string) => p.replace(/^\/__api/, ''),
      },
    },
  },
  build: {
    rollupOptions: {
      // The chrome-free embeddable map (embed.html, src/embed) is a separate
      // build into the same dist: vite.embed.config.ts.
      // Each of these names every importer, one line per chunk; Netlify's build
      // log fails outright on the volume.
      onwarn(warning, warn) {
        if (warning.message.includes('dynamic import will not move module')) return
        warn(warning)
      },
    },
  },
})
