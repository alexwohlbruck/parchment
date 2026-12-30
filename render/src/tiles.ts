import { createHash } from 'node:crypto'
import type { DiskCache } from './disk-cache.ts'
import type { EncodedTile, RenderJob } from './messages.ts'
import type { Priority } from './pool.ts'
import { FORMATS, SCALES, isTile, metatileOf, tileKey, type Format, type Tile } from './tile-math.ts'

export interface TileRequest extends Tile {
  version: string
  variant: string
  scale: number
  format: Format
}

const PATH = /^\/tiles\/([\w.-]{1,40})\/([a-z0-9-]{1,32})\/(\d)\/(\d{1,2})\/(\d{1,7})\/(\d{1,7})\.(webp|png)$/

/** `/tiles/{version}/{variant}/{scale}/{z}/{x}/{y}.{webp|png}`, or null when it isn't a tile. */
export function parseTilePath(path: string): TileRequest | null {
  const m = PATH.exec(path)
  if (!m) return null
  const [, version, variant, scale, z, x, y, format] = m
  const request = { version, variant, scale: Number(scale), z: Number(z), x: Number(x), y: Number(y), format: format as Format }
  if (!(SCALES as readonly number[]).includes(request.scale) || !FORMATS.includes(request.format) || !isTile(request)) return null
  return request
}

export const etagOf = (data: Uint8Array) => `"${createHash('sha1').update(data).digest('hex').slice(0, 20)}"`

type Render = (job: RenderJob, priority?: Priority) => Promise<EncodedTile[]>

/** Answers a tile from the disk cache or renders its metatile once, however many requests are waiting on it. */
export class TileStore {
  private readonly inflight = new Map<string, Promise<EncodedTile[]>>()
  private readonly cache: DiskCache
  private readonly renderJob: Render

  constructor(cache: DiskCache, render: Render) {
    this.cache = cache
    this.renderJob = render
  }

  async get(req: TileRequest, priority: Priority = 'interactive'): Promise<{ data: Buffer; hit: boolean }> {
    const key = tileKey(req.version, req.variant, req.scale, req, req.format)
    const cached = await this.cache.get(key)
    if (cached) return { data: cached, hit: true }

    const meta = metatileOf(req)
    const metaKey = `${req.version}/${req.variant}/${req.scale}/${req.format}/${meta.z}/${meta.x0}/${meta.y0}`
    let pending = this.inflight.get(metaKey)
    if (!pending) {
      pending = this.renderJob({ variant: req.variant, meta, scale: req.scale, format: req.format }, priority)
        .then(async (tiles) => {
          await Promise.all(tiles.map((t) => this.cache.put(tileKey(req.version, req.variant, req.scale, { z: meta.z, x: t.x, y: t.y }, req.format), t.data)))
          return tiles
        })
        .finally(() => this.inflight.delete(metaKey))
      this.inflight.set(metaKey, pending)
    }
    const tile = (await pending).find((t) => t.x === req.x && t.y === req.y)
    if (!tile) throw new Error(`metatile ${metaKey} has no ${req.x}/${req.y}`)
    return { data: Buffer.from(tile.data), hit: false }
  }
}
