import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { DiskCache } from './disk-cache.ts'
import type { RenderJob } from './messages.ts'
import { metatileTiles } from './tile-math.ts'
import { TileStore, parseTilePath } from './tiles.ts'

describe('parseTilePath', () => {
  it('reads a tile path', () => {
    assert.deepEqual(parseTilePath('/tiles/abc123def456/watch-dark/2/15/9650/12318.webp'), {
      version: 'abc123def456', variant: 'watch-dark', scale: 2, z: 15, x: 9650, y: 12318, format: 'webp',
    })
  })

  it('rejects scales, formats and tiles out of range', () => {
    for (const path of [
      '/tiles/v/watch-dark/3/15/0/0.webp',
      '/tiles/v/watch-dark/2/15/0/0.jpg',
      '/tiles/v/watch-dark/2/19/0/0.webp',
      '/tiles/v/watch-dark/2/2/4/0.webp',
      '/tiles/v/../2/2/0/0.webp',
    ]) assert.equal(parseTilePath(path), null, path)
  })
})

describe('TileStore', () => {
  const request = { version: 'v1', variant: 'watch-dark', scale: 2, format: 'webp' as const, z: 15, x: 9651, y: 12318 }

  async function setup() {
    const dir = await mkdtemp(join(tmpdir(), 'render-tiles-'))
    const jobs: RenderJob[] = []
    const render = async (job: RenderJob) => {
      jobs.push(job)
      await new Promise((r) => setTimeout(r, 5))
      return metatileTiles(job.meta).map((t) => ({ x: t.x, y: t.y, data: Buffer.from(`${t.x}/${t.y}`) }))
    }
    return { dir, jobs, store: new TileStore(new DiskCache(dir, 1024 ** 2), render) }
  }

  it('renders a metatile once for every request waiting on it, then serves its tiles from disk', async () => {
    const { dir, jobs, store } = await setup()
    try {
      const [a, b] = await Promise.all([store.get(request), store.get({ ...request, x: 9650, y: 12319 })])
      assert.equal(jobs.length, 1)
      assert.deepEqual(jobs[0].meta, { z: 15, x0: 9650, y0: 12318, size: 2 })
      assert.equal(a.data.toString(), '9651/12318')
      assert.equal(b.data.toString(), '9650/12319')
      assert.equal(a.hit, false)

      const again = await store.get({ ...request, x: 9651, y: 12319 })
      assert.equal(again.hit, true)
      assert.equal(again.data.toString(), '9651/12319')
      assert.equal(jobs.length, 1)
    } finally {
      await rm(dir, { recursive: true, force: true })
    }
  })

  it('keeps versions apart', async () => {
    const { dir, jobs, store } = await setup()
    try {
      await store.get(request)
      await store.get({ ...request, version: 'v2' })
      assert.equal(jobs.length, 2)
    } finally {
      await rm(dir, { recursive: true, force: true })
    }
  })
})

describe('DiskCache', () => {
  it('evicts the least recently used tiles past its size, and reindexes after a restart', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'render-cache-'))
    try {
      const cache = new DiskCache(dir, 100)
      await cache.put('a', Buffer.alloc(40))
      await cache.put('b', Buffer.alloc(40))
      await cache.get('a')
      await cache.put('c', Buffer.alloc(40))
      assert.ok(await cache.get('a'))
      assert.equal(await cache.get('b'), null)
      assert.ok(await cache.get('c'))

      const reopened = new DiskCache(dir, 100)
      await reopened.load()
      assert.deepEqual(reopened.stats, { files: 2, bytes: 80, maxBytes: 100, pinned: 0 })
    } finally {
      await rm(dir, { recursive: true, force: true })
    }
  })
})
