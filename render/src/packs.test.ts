import { afterEach, beforeEach, describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readdir, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { DiskCache } from './disk-cache.ts'
import { PackError, PackStore, coverTiles, type PackSpec } from './packs.ts'
import { piecesOf } from './pmtiles.ts'
import { tileKey } from './tile-math.ts'
import type { TileRequest } from './tiles.ts'

const SPEC: PackSpec = {
  version: 'v1',
  variant: 'watch-dark',
  scale: 2,
  format: 'webp',
  cover: [{ z: 14, rows: [[6400, 4500, 4502], [6401, 4500, 4502]] }, { z: 15, rows: [[12800, 9000, 9001]] }],
}

const tileBytes = (t: { z: number; x: number; y: number }) => Buffer.from(`tile ${t.z}/${t.x}/${t.y}`)

describe('PackStore', () => {
  let dir: string
  let cache: DiskCache
  let rendered: TileRequest[]
  let version: string | null
  let fail = false

  const store = (opts: Partial<ConstructorParameters<typeof PackStore>[3]> = {}) =>
    new PackStore(cache, async (tile) => {
      if (fail) throw new Error('render failed')
      rendered.push(tile)
      const data = tileBytes(tile)
      await cache.put(tileKey(tile.version, tile.variant, tile.scale, tile, tile.format), data)
      return { data }
    }, join(dir, '.packs'), { maxBytes: 10_000, keepMs: 1_000, maxQueued: 4, maxTiles: 100, currentVersion: () => version, ...opts })

  beforeEach(async () => {
    dir = await mkdtemp(join(tmpdir(), 'packs-'))
    cache = new DiskCache(dir, 10_000_000)
    await cache.load()
    rendered = []
    version = 'v1'
    fail = false
  })
  afterEach(() => rm(dir, { recursive: true, force: true }))

  it('renders each tile once and lays out a ready archive over the cached tiles', async () => {
    const packs = store()
    const created = packs.create(SPEC, 1_000)
    assert.equal(created.tileCount, 8)
    await packs.idle()
    assert.equal(rendered.length, 8)
    const info = packs.status(created.id)!
    assert.equal(info.status, 'ready')
    assert.equal(info.progress, 1)

    const file = packs.file(created.id)!
    assert.equal(file.archive.bytes, info.bytes)
    const pieces = piecesOf(file.archive, 0, file.archive.bytes - 1).filter((p) => p.kind === 'tile')
    const tiles = await Promise.all(pieces.map((p) => file.read(p.index)))
    assert.deepEqual(tiles.map(String).sort(), coverTiles(SPEC.cover).map((t) => String(tileBytes(t))).sort())
  })

  it('shares a pack between identical requests and skips tiles already cached', async () => {
    await cache.put(tileKey('v1', 'watch-dark', 2, { z: 15, x: 9000, y: 12800 }, 'webp'), tileBytes({ z: 15, x: 9000, y: 12800 }))
    const packs = store()
    const a = packs.create(SPEC, 1_000)
    const b = packs.create(structuredClone(SPEC), 1_000)
    assert.equal(a.id, b.id)
    await packs.idle()
    assert.equal(rendered.length, 7)
  })

  it('refuses another version, a malformed cover, and packs past the byte budget', () => {
    const packs = store()
    assert.throws(() => packs.create({ ...SPEC, version: 'v0' }, 1), (e: PackError) => e.code === 'stale')
    assert.throws(() => packs.create({ ...SPEC, cover: [{ z: 14, rows: [[6400, 4502, 4500]] }] }, 1), (e: PackError) => e.code === 'invalid')
    assert.throws(() => packs.create({ ...SPEC, cover: [{ z: 3, rows: [[0, 0, 200]] }] }, 1), (e: PackError) => e.code === 'invalid')
    assert.throws(() => packs.create(SPEC, 20_000), (e: PackError) => e.code === 'full')
  })

  it('keeps pinned tiles through eviction', async () => {
    cache = new DiskCache(dir, 200)
    await cache.load()
    const packs = store()
    const { id } = packs.create(SPEC, 100)
    await packs.idle()
    for (let i = 0; i < 20; i++) await cache.put(`other/${i}.webp`, Buffer.alloc(50))
    const file = packs.file(id)!
    for (let i = 0; i < file.archive.tiles.length; i++) assert.ok(await file.read(i))
  })

  it('fails a pack whose renders keep failing', async () => {
    fail = true
    const packs = store()
    const { id } = packs.create(SPEC, 100)
    await packs.idle()
    assert.equal(packs.status(id)!.status, 'failed')
    assert.equal(packs.file(id), null)
  })

  it('picks up where it left off after a restart, and sweeps packs left unused', async () => {
    const first = store()
    const { id } = first.create(SPEC, 100)
    await first.idle()
    await new Promise((r) => setTimeout(r, 20))
    const second = store()
    await second.load()
    assert.equal(second.status(id)!.status, 'ready')
    assert.equal(await second.sweep(Date.now() + 2_000), 1)
    assert.equal(second.status(id), null)
    assert.deepEqual((await readdir(join(dir, '.packs'))).filter((n) => n.endsWith('.json')), [])
  })
})
