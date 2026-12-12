// One render process: one mbgl.Map in tile mode, its sources fetched here, its tiles encoded here.
import { createRequire } from 'node:module'
import { config } from './config.ts'
import { MemoryCache } from './memory-cache.ts'
import { cropOf, metatileTiles, renderView, TILE_POINTS, type Format, type Metatile } from './tile-math.ts'
import type { FromWorker, ToWorker } from './messages.ts'

const require = createRequire(import.meta.url)
const mbgl = require('@maplibre/maplibre-gl-native')
const sharp = require('sharp')
sharp.concurrency(1)
sharp.cache(false)

const RATIO = 2
const sources = new MemoryCache(config.workerSourceCacheBytes)
let styles: Record<string, object> = {}
let loaded: string | null = null

const send = (message: FromWorker) => process.send!(message)

async function fetchResource(url: string): Promise<Buffer | null> {
  const isTile = url.startsWith(config.tilesOrigin)
  const target = isTile ? url.split('?')[0] : url
  const hit = sources.get(target)
  if (hit) return hit
  const res = await fetch(target, {
    headers: isTile && config.tilesKey ? { Authorization: `Bearer ${config.tilesKey}` } : {},
    signal: AbortSignal.timeout(config.sourceTimeoutMs),
  })
  if (res.status === 204 || res.status === 404) return null
  if (!res.ok) throw new Error(`${res.status} ${target}`)
  const data = Buffer.from(await res.arrayBuffer())
  sources.set(target, data)
  return data
}

// callback() with no arguments is "no content"; callback(null, {}) hands the engine a null body and segfaults it.
function request(req: { url: string }, callback: (err?: Error | null, res?: { data: Buffer }) => void) {
  fetchResource(req.url).then(
    (data) => (data?.length ? callback(null, { data }) : callback()),
    (err) => callback(err),
  )
}

const map = new mbgl.Map({ request, ratio: RATIO, mode: 'tile' })

function render(options: object): Promise<Buffer> {
  return new Promise((resolve, reject) => map.render(options, (err: Error | null, px: Buffer) => (err ? reject(err) : resolve(px))))
}

function encode(image: any, format: Format) {
  return format === 'webp' ? image.webp({ quality: config.webpQuality, smartSubsample: true }).toBuffer() : image.png({ palette: true, quality: 90, effort: 7, compressionLevel: 9 }).toBuffer()
}

async function renderMetatile(variant: string, meta: Metatile, scale: number, format: Format) {
  if (loaded !== variant) {
    map.load(styles[variant])
    loaded = variant
  }
  const view = renderView(meta)
  const pixels = await render({ zoom: view.zoom, center: view.center, width: view.width, height: view.height })
  const raw = { raw: { width: view.width * RATIO, height: view.height * RATIO, channels: 4 as const, premultiplied: true } }
  const out = TILE_POINTS * scale
  return Promise.all(
    metatileTiles(meta).map(async (tile) => {
      const box = cropOf(tile, meta, view.factor, RATIO)
      const crop = sharp(pixels, raw).extract(box)
      const sized = box.width === out ? crop : crop.resize(out, out, { kernel: 'lanczos3' })
      return { x: tile.x, y: tile.y, data: await encode(sized, format) }
    }),
  )
}

process.on('message', async (message: ToWorker) => {
  if (message.type === 'styles') {
    styles = message.styles
    loaded = null
    return
  }
  const started = performance.now()
  try {
    const tiles = await renderMetatile(message.variant, message.meta, message.scale, message.format)
    send({ type: 'done', id: message.id, tiles, ms: performance.now() - started })
  } catch (err) {
    send({ type: 'error', id: message.id, message: (err as Error).message })
  }
})

send({ type: 'ready' })
