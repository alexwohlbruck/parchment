// parchment-render: the watch map's raster tiles (spec 31i), drawn by our MapLibre Native fork. Internal only.
import { createServer, type IncomingMessage, type ServerResponse } from 'node:http'
import { fileURLToPath } from 'node:url'
import { config } from './config.ts'
import { DiskCache } from './disk-cache.ts'
import { QueueFullError, RenderPool } from './pool.ts'
import { PackError, PackStore, type PackSpec } from './packs.ts'
import { parseRange, piecesOf } from './pmtiles.ts'
import { loadWatchStyles, type WatchStyles } from './style.ts'
import { TileStore, etagOf, parseTilePath } from './tiles.ts'

const origins = { assets: config.assetsOrigin, tiles: config.tilesOrigin, stylesDir: config.stylesDir }
const cache = new DiskCache(config.cacheDir, config.cacheMaxBytes)
const pool = new RenderPool(fileURLToPath(new URL('./worker.ts', import.meta.url)), config.workers, config.queueMax, config.renderTimeoutMs)
const store = new TileStore(cache, (job, priority) => pool.render(job, priority))
let current: WatchStyles | null = null
const started = Date.now()
const packs = new PackStore(cache, (tile) => store.get(tile, 'background'), config.packsDir, {
  maxBytes: config.packsMaxBytes,
  keepMs: config.packKeepMs,
  maxQueued: config.packQueueMax,
  maxTiles: config.packMaxTiles,
  currentVersion: () => current?.version ?? null,
})
const PACK_PATH = /^\/packs\/([0-9a-f]{32})(\/file)?$/
const PACK_ERRORS: Record<PackError['code'], [number, string]> = {
  invalid: [400, 'Not a pack'],
  stale: [409, 'Not the current version'],
  full: [507, 'Pack storage is full'],
  busy: [503, 'Too many packs queued'],
}

async function readJson(req: IncomingMessage, limit = 4 * 1024 ** 2): Promise<unknown> {
  let size = 0
  const chunks: Buffer[] = []
  for await (const chunk of req) {
    size += chunk.length
    if (size > limit) throw new Error('body too large')
    chunks.push(chunk)
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'))
}

async function sendPack(req: IncomingMessage, res: ServerResponse, id: string) {
  const file = packs.file(id)
  if (!file) return json(res, 404, { error: 'No ready pack' })
  const { archive, etag } = file
  const size = archive.bytes
  const rangeHeader = req.headers.range
  const ifRange = req.headers['if-range']
  const range = rangeHeader && (!ifRange || ifRange === etag) ? parseRange(rangeHeader, size) : null
  if (rangeHeader && !range && (!ifRange || ifRange === etag)) {
    res.writeHead(416, { 'Content-Range': `bytes */${size}` })
    return res.end()
  }
  const { start, end } = range ?? { start: 0, end: size - 1 }
  const headers: Record<string, string> = {
    'Content-Type': 'application/vnd.pmtiles',
    'Content-Length': String(end - start + 1),
    'Accept-Ranges': 'bytes',
    ETag: etag,
    ...(range ? { 'Content-Range': `bytes ${start}-${end}/${size}` } : {}),
  }
  res.writeHead(range ? 206 : 200, headers)
  if (req.method === 'HEAD') return res.end()
  let closed = false
  res.on('close', () => (closed = true))
  for (const piece of piecesOf(archive, start, end)) {
    if (closed) return
    const data = piece.kind === 'prefix' ? archive.prefix : await file.read(piece.index)
    if (!data) return res.destroy(new Error('pack tile missing'))
    const slice = data.subarray(piece.start, piece.end + 1)
    if (!res.write(slice)) await new Promise((resolve) => res.once('drain', resolve))
  }
  res.end()
}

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
  if (path === '/packs' && req.method === 'POST') {
    try {
      const { spec, estimatedBytes } = (await readJson(req)) as { spec: PackSpec; estimatedBytes: number }
      return json(res, 202, packs.create(spec, Number(estimatedBytes) || 0))
    } catch (err) {
      if (err instanceof PackError) {
        const [status, error] = PACK_ERRORS[err.code]
        return json(res, status, { error, current: current?.version ?? null }, err.code === 'busy' ? { 'Retry-After': '60' } : {})
      }
      return json(res, 400, { error: 'Not a pack' })
    }
  }
  if (req.method !== 'GET' && req.method !== 'HEAD') return json(res, 405, { error: 'Method not allowed' })

  const packPath = PACK_PATH.exec(path)
  if (packPath) {
    if (packPath[2]) return sendPack(req, res, packPath[1])
    const info = packs.status(packPath[1])
    return info ? json(res, 200, info) : json(res, 404, { error: 'No such pack' })
  }

  if (path === '/health') {
    const stats = pool.stats
    const ok = !!current && stats.ready > 0
    return json(res, ok ? 200 : 503, { status: ok ? 'ok' : 'starting', version: current?.version ?? null, uptimeS: Math.round((Date.now() - started) / 1000), pool: stats, cache: cache.stats, packs: packs.stats })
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

await packs.load().catch((err) => console.error(`packs failed to load: ${err.message}`))
await cache.load().catch((err) => console.error(`cache index failed: ${err.message}`))
await refreshStyles()
setInterval(refreshStyles, config.stylePollMs).unref()
setInterval(() => void packs.sweep(), 60 * 60 * 1000).unref()
server.listen(config.port, () => console.log(`parchment-render on :${config.port}, ${config.workers} workers`))

for (const signal of ['SIGTERM', 'SIGINT'] as const) {
  process.on(signal, () => {
    pool.close()
    server.close(() => process.exit(0))
    setTimeout(() => process.exit(0), 5000).unref()
  })
}
