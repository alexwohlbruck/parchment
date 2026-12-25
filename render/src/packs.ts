// Offline packs (spec 31l): a pack is a list of tiles pinned in the render cache plus the PMTiles layout over them.
// No archive is written to disk; a download streams the pinned tiles behind a prefix built from their lengths.
import { createHash } from 'node:crypto'
import { mkdir, readFile, readdir, rename, unlink, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import type { DiskCache } from './disk-cache.ts'
import { buildArchive, type Archive } from './pmtiles.ts'
import { QueueFullError } from './pool.ts'
import { FORMATS, SCALES, isTile, tileKey, type Format, type Tile } from './tile-math.ts'
import type { TileRequest } from './tiles.ts'

export interface PackZoom {
  z: number
  rows: [number, number, number][]
}

export interface PackSpec {
  version: string
  variant: string
  scale: number
  format: Format
  cover: PackZoom[]
}

export type PackStatus = 'queued' | 'rendering' | 'ready' | 'failed'

interface PackMeta extends PackSpec {
  id: string
  tileCount: number
  estimatedBytes: number
  status: PackStatus
  done: number
  /** Bytes per tile in cover order, once rendered. */
  lengths: number[]
  /** The whole archive's size, once ready. */
  bytes: number | null
  createdAt: number
  usedAt: number
}

export interface PackInfo {
  id: string
  status: PackStatus
  progress: number
  tileCount: number
  bytes: number | null
  version: string
}

export interface PackOptions {
  maxBytes: number
  keepMs: number
  maxQueued: number
  maxTiles: number
  currentVersion: () => string | null
}

type GetTile = (tile: TileRequest) => Promise<{ data: Buffer }>

export class PackError extends Error {
  readonly code: 'invalid' | 'stale' | 'full' | 'busy'
  constructor(code: PackError['code']) {
    super(code)
    this.code = code
  }
}

export function packId(spec: PackSpec): string {
  const { version, variant, scale, format, cover } = spec
  return createHash('sha256').update(JSON.stringify({ version, variant, scale, format, cover })).digest('hex').slice(0, 32)
}

export function coverTiles(cover: PackZoom[]): Tile[] {
  const tiles: Tile[] = []
  for (const { z, rows } of cover) for (const [y, x0, x1] of rows) for (let x = x0; x <= x1; x++) tiles.push({ z, x, y })
  return tiles
}

export function validSpec(spec: PackSpec, maxTiles: number): boolean {
  if (!spec || typeof spec.version !== 'string' || typeof spec.variant !== 'string') return false
  if (!(SCALES as readonly number[]).includes(spec.scale) || !FORMATS.includes(spec.format) || !Array.isArray(spec.cover)) return false
  let count = 0
  for (const zoom of spec.cover) {
    if (!Array.isArray(zoom?.rows)) return false
    for (const row of zoom.rows) {
      if (!Array.isArray(row) || row.length !== 3) return false
      const [y, x0, x1] = row
      if (!isTile({ z: zoom.z, x: x0, y }) || !isTile({ z: zoom.z, x: x1, y }) || x1 < x0) return false
      count += x1 - x0 + 1
      if (count > maxTiles) return false
    }
  }
  return count > 0
}

const PERSIST_EVERY_MS = 5_000
const IN_FLIGHT = 8
const ATTEMPTS = 3

export class PackStore {
  private readonly packs = new Map<string, PackMeta>()
  private readonly archives = new Map<string, Archive>()
  private readonly queue: string[] = []
  private readonly writes = new Map<string, Promise<void>>()
  private building = false
  private readonly cache: DiskCache
  private readonly getTile: GetTile
  private readonly dir: string
  private readonly options: PackOptions

  constructor(cache: DiskCache, getTile: GetTile, dir: string, options: PackOptions) {
    this.cache = cache
    this.getTile = getTile
    this.dir = dir
    this.options = options
  }

  get stats() {
    const metas = [...this.packs.values()]
    return { packs: metas.length, queued: this.queue.length, bytes: this.reservedBytes(), maxBytes: this.options.maxBytes, ready: metas.filter((m) => m.status === 'ready').length }
  }

  /** Reads the packs an earlier run left and pins their tiles. Call before the cache's own load evicts anything. */
  async load(): Promise<void> {
    await mkdir(this.dir, { recursive: true })
    for (const name of await readdir(this.dir)) {
      if (!name.endsWith('.json')) continue
      const meta = JSON.parse(await readFile(join(this.dir, name), 'utf8')) as PackMeta
      this.packs.set(meta.id, meta)
      if (meta.status === 'failed') continue
      this.pinAll(meta)
      if (meta.status !== 'ready') this.enqueue(meta.id)
    }
  }

  create(spec: PackSpec, estimatedBytes: number): PackInfo {
    if (!validSpec(spec, this.options.maxTiles)) throw new PackError('invalid')
    if (spec.version !== this.options.currentVersion()) throw new PackError('stale')
    const id = packId(spec)
    const existing = this.packs.get(id)
    if (existing && existing.status !== 'failed') {
      existing.usedAt = Date.now()
      void this.persist(existing)
      return this.info(existing)
    }
    if (this.queue.length >= this.options.maxQueued) throw new PackError('busy')
    if (this.reservedBytes() + estimatedBytes > this.options.maxBytes) throw new PackError('full')
    const tileCount = coverTiles(spec.cover).length
    const now = Date.now()
    const meta: PackMeta = {
      id, version: spec.version, variant: spec.variant, scale: spec.scale, format: spec.format, cover: spec.cover,
      tileCount, estimatedBytes, status: 'queued', done: 0, lengths: [], bytes: null, createdAt: now, usedAt: now,
    }
    this.packs.set(id, meta)
    this.pinAll(meta)
    void this.persist(meta)
    this.enqueue(id)
    return this.info(meta)
  }

  status(id: string): PackInfo | null {
    const meta = this.packs.get(id)
    return meta ? this.info(meta) : null
  }

  /** The layout of a ready pack and a reader for its tiles, marking it used. */
  file(id: string): { archive: Archive; etag: string; read: (index: number) => Promise<Buffer | null> } | null {
    const meta = this.packs.get(id)
    if (!meta || meta.status !== 'ready') return null
    if (Date.now() - meta.usedAt > 60_000) {
      meta.usedAt = Date.now()
      void this.persist(meta)
    }
    let archive = this.archives.get(id)
    if (!archive) {
      const tiles = coverTiles(meta.cover).map((t, i) => ({ ...t, length: meta.lengths[i] }))
      archive = buildArchive(tiles, meta.format)
      if (this.archives.size >= 4) this.archives.delete(this.archives.keys().next().value!)
      this.archives.set(id, archive)
    }
    const built = archive
    return {
      archive: built,
      etag: `"${id.slice(0, 20)}-${built.bytes}"`,
      read: async (index) => {
        const tile = built.tiles[index]
        const data = await this.cache.get(this.key(meta, tile))
        if (!data || data.length !== tile.length) {
          this.fail(meta, `tile ${tile.z}/${tile.x}/${tile.y} left the cache`)
          return null
        }
        return data
      },
    }
  }

  /** Drops packs nobody has made or downloaded for `keepMs`, unpinning their tiles. */
  async sweep(now = Date.now()): Promise<number> {
    let removed = 0
    for (const meta of [...this.packs.values()]) {
      if (now - meta.usedAt < this.options.keepMs || this.queue.includes(meta.id)) continue
      if (meta.status !== 'failed') this.unpinAll(meta)
      this.packs.delete(meta.id)
      this.archives.delete(meta.id)
      await unlink(join(this.dir, `${meta.id}.json`)).catch(() => {})
      removed++
    }
    return removed
  }

  /** Resolves once nothing is queued or building; for tests. */
  async idle(): Promise<void> {
    while (this.building || this.queue.length) await new Promise((r) => setTimeout(r, 5))
  }

  private info(meta: PackMeta): PackInfo {
    return {
      id: meta.id,
      status: meta.status,
      progress: meta.tileCount ? meta.done / meta.tileCount : 0,
      tileCount: meta.tileCount,
      bytes: meta.status === 'ready' ? meta.bytes : null,
      version: meta.version,
    }
  }

  private reservedBytes(): number {
    let bytes = 0
    for (const meta of this.packs.values()) {
      if (meta.status === 'failed') continue
      bytes += meta.status === 'ready' ? meta.lengths.reduce((a, b) => a + b, 0) : meta.estimatedBytes
    }
    return bytes
  }

  private key(meta: PackMeta, tile: Tile) {
    return tileKey(meta.version, meta.variant, meta.scale, tile, meta.format)
  }

  private pinAll(meta: PackMeta) {
    for (const tile of coverTiles(meta.cover)) this.cache.pin(this.key(meta, tile))
  }

  private unpinAll(meta: PackMeta) {
    for (const tile of coverTiles(meta.cover)) this.cache.unpin(this.key(meta, tile))
  }

  private fail(meta: PackMeta, why: string) {
    if (meta.status === 'failed') return
    console.error(`pack ${meta.id} failed: ${why}`)
    meta.status = 'failed'
    this.unpinAll(meta)
    this.archives.delete(meta.id)
    void this.persist(meta)
  }

  private enqueue(id: string) {
    if (!this.queue.includes(id)) this.queue.push(id)
    void this.drain()
  }

  private async drain() {
    if (this.building) return
    this.building = true
    try {
      while (this.queue.length) {
        while (!this.options.currentVersion()) await new Promise((r) => setTimeout(r, 1_000))
        const meta = this.packs.get(this.queue[0])
        if (meta) await this.build(meta).catch((err) => this.fail(meta, (err as Error).message))
        this.queue.shift()
      }
    } finally {
      this.building = false
    }
  }

  private async build(meta: PackMeta) {
    const tiles = coverTiles(meta.cover)
    const lengths = new Array<number>(tiles.length)
    meta.status = 'rendering'
    meta.done = 0
    let persistedAt = Date.now()
    let next = 0

    const one = async (index: number) => {
      const tile = tiles[index]
      const known = this.cache.sizeOf(this.key(meta, tile))
      if (known !== undefined) return known
      for (let attempt = 1; ; attempt++) {
        if (meta.version !== this.options.currentVersion()) throw new Error('the styles changed')
        try {
          const { data } = await this.getTile({ ...tile, version: meta.version, variant: meta.variant, scale: meta.scale, format: meta.format })
          return data.length
        } catch (err) {
          if (!(err instanceof QueueFullError) && attempt >= ATTEMPTS) throw err
          await new Promise((r) => setTimeout(r, err instanceof QueueFullError ? 2_000 : 500))
        }
      }
    }

    const lane = async () => {
      while (next < tiles.length) {
        const index = next++
        lengths[index] = await one(index)
        meta.done++
        if (Date.now() - persistedAt > PERSIST_EVERY_MS) {
          persistedAt = Date.now()
          void this.persist(meta)
        }
      }
    }
    await Promise.all(Array.from({ length: Math.min(IN_FLIGHT, tiles.length) }, lane))
    meta.lengths = lengths
    meta.bytes = buildArchive(tiles.map((t, i) => ({ ...t, length: lengths[i] })), meta.format).bytes
    meta.status = 'ready'
    await this.persist(meta)
  }

  private persist(meta: PackMeta): Promise<void> {
    const body = JSON.stringify(meta)
    const path = join(this.dir, `${meta.id}.json`)
    const write = (this.writes.get(meta.id) ?? Promise.resolve()).then(async () => {
      await mkdir(this.dir, { recursive: true })
      await writeFile(`${path}.tmp`, body)
      await rename(`${path}.tmp`, path)
    }).catch((err) => console.error(`pack ${meta.id} not saved: ${(err as Error).message}`))
    this.writes.set(meta.id, write)
    return write
  }
}
