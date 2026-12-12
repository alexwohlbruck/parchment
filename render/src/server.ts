// parchment-render: the watch map's raster tiles (spec 31i), drawn by our MapLibre Native fork. Internal only.
import { createServer, type ServerResponse } from 'node:http'
import { fileURLToPath } from 'node:url'
import { config } from './config.ts'
import { DiskCache } from './disk-cache.ts'
import { QueueFullError, RenderPool } from './pool.ts'
import { loadWatchStyles, type WatchStyles } from './style.ts'
import { TileStore, etagOf, parseTilePath } from './tiles.ts'

const origins = { assets: config.assetsOrigin, tiles: config.tilesOrigin, stylesDir: config.stylesDir }
const cache = new DiskCache(config.cacheDir, config.cacheMaxBytes)
const pool = new RenderPool(fileURLToPath(new URL('./worker.ts', import.meta.url)), config.workers, config.queueMax, config.renderTimeoutMs)
const store = new TileStore(cache, (job) => pool.render(job), config.metatile)
let current: WatchStyles | null = null
const started = Date.now()

async function refreshStyles() {
  try {
    const next = await loadWatchStyles(origins, config.dataEpoch)
    if (next.version === current?.version) return
    console.log(`watch styles ${next.version} (${Object.keys(next.variants).join(', ')})`)
    current = next
    pool.setStyles(Object.fromEntries(Object.entries(next.variants).map(([key, v]) => [key, v.style])))
  } catch (err) {
    console.error(`style refresh failed: ${(err as Error).message}`)
  }
}

function json(res: ServerResponse, status: number, body: unknown, headers: Record<string, string> = {}) {
  res.writeHead(status, { 'Content-Type': 'application/json', ...headers })
  res.end(JSON.stringify(body))
}

function manifest(styles: WatchStyles) {
  return {
    version: styles.version,
    variants: Object.keys(styles.variants),
    background: Object.fromEntries(Object.entries(styles.variants).map(([key, v]) => [key, v.background])),
  }
}

const server = createServer(async (req, res) => {
  const path = new URL(req.url ?? '/', 'http://render').pathname
  if (req.method !== 'GET' && req.method !== 'HEAD') return json(res, 405, { error: 'Method not allowed' })

  if (path === '/health') {
    const stats = pool.stats
    const ok = !!current && stats.ready > 0
    return json(res, ok ? 200 : 503, { status: ok ? 'ok' : 'starting', version: current?.version ?? null, uptimeS: Math.round((Date.now() - started) / 1000), pool: stats, cache: cache.stats })
  }
  if (!current) return json(res, 503, { error: 'Styles not loaded' }, { 'Retry-After': '5' })
  if (path === '/manifest') return json(res, 200, manifest(current))

  const tile = parseTilePath(path)
  if (!tile || !current.variants[tile.variant]) return json(res, 404, { error: 'Not a tile' })
  if (tile.version !== current.version) return json(res, 409, { error: 'Not the current version', current: current.version })

  const begun = performance.now()
  try {
    const { data, hit } = await store.get(tile)
    const etag = etagOf(data)
    const headers = { ETag: etag, 'X-Cache': hit ? 'HIT' : 'MISS', 'Server-Timing': `render;dur=${(performance.now() - begun).toFixed(0)}` }
    if (req.headers['if-none-match'] === etag) {
      res.writeHead(304, headers)
      return res.end()
    }
    res.writeHead(200, { ...headers, 'Content-Type': `image/${tile.format}`, 'Content-Length': String(data.length) })
    res.end(req.method === 'HEAD' ? undefined : data)
  } catch (err) {
    if (err instanceof QueueFullError) return json(res, 503, { error: 'Renderer busy' }, { 'Retry-After': '2' })
    console.error(`render ${path} failed: ${(err as Error).message}`)
    json(res, 502, { error: 'Render failed' })
  }
})

await cache.load().catch((err) => console.error(`cache index failed: ${err.message}`))
await refreshStyles()
setInterval(refreshStyles, config.stylePollMs).unref()
server.listen(config.port, () => console.log(`parchment-render on :${config.port}, ${config.workers} workers`))

for (const signal of ['SIGTERM', 'SIGINT'] as const) {
  process.on(signal, () => {
    pool.close()
    server.close(() => process.exit(0))
    setTimeout(() => process.exit(0), 5000).unref()
  })
}
