import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'
import { authMockModule, resetAuth, setAuthScopes, setAuthUser } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import type { CreatePackResult, PackFileResult, PackStatusResult } from '../../services/tiles/raster-pack.service'

const PACK_ID = 'a'.repeat(32)
let created: CreatePackResult = { kind: 'created', packId: PACK_ID, tileCount: 550, estimatedBytes: 13_200_000 }
let packStatus: PackStatusResult = { kind: 'pack', pack: { status: 'rendering', progress: 0.4, bytes: null, version: 'v1' } }
let file: () => PackFileResult = () => ({ kind: 'file', response: new Response('PMTiles', { status: 200, headers: { 'Content-Length': '7', ETag: '"e"' } }) })
const createCalls: unknown[] = []
const fileCalls: unknown[][] = []

mock.module('../../middleware/auth.middleware', () => authMockModule())
mock.module('../../services/tiles/raster-pack.service', () => ({
  createRasterPack: async (request: unknown) => {
    createCalls.push(request)
    return created
  },
  getRasterPack: async () => packStatus,
  getRasterPackFile: async (...args: unknown[]) => {
    fileCalls.push(args)
    return file()
  },
}))

const controller = (await import('./raster-pack.controller')).default
const app = createTestApp(controller)
const AREA = { bounds: { west: -80.86, south: 35.21, east: -80.83, north: 35.24 }, variant: 'watch-dark' }

const post = (body: unknown) =>
  app.handle(new Request('http://localhost/tiles/raster/packs', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }))

beforeEach(() => {
  resetAuth()
  created = { kind: 'created', packId: PACK_ID, tileCount: 550, estimatedBytes: 13_200_000 }
  packStatus = { kind: 'pack', pack: { status: 'rendering', progress: 0.4, bytes: null, version: 'v1' } }
  file = () => ({ kind: 'file', response: new Response('PMTiles', { status: 200, headers: { 'Content-Length': '7', ETag: '"e"' } }) })
  createCalls.length = 0
  fileCalls.length = 0
})

afterAll(() => resetAuth())

describe('POST /tiles/raster/packs', () => {
  test('queues an area as WebP at 2× unless told otherwise', async () => {
    const res = await post(AREA)
    expect(res.status).toBe(202)
    expect(await res.json()).toEqual({ packId: PACK_ID, tileCount: 550, estimatedBytes: 13_200_000 })
    expect(createCalls[0]).toEqual({ shape: { kind: 'bounds', bounds: AREA.bounds }, variant: 'watch-dark', scale: 2, format: 'webp', minZoom: undefined, maxZoom: undefined })
  })

  test('takes a route corridor', async () => {
    const res = await post({ corridor: { polyline: [[-80.84, 35.22], [-80.83, 35.23]], bufferMetres: 300 }, variant: 'watch-light', format: 'png', minZoom: 13, maxZoom: 16 })
    expect(res.status).toBe(202)
    expect(createCalls[0]).toMatchObject({ shape: { kind: 'corridor', bufferMetres: 300 }, format: 'png', minZoom: 13, maxZoom: 16 })
  })

  test('wants exactly one of bounds and corridor', async () => {
    expect((await post({ variant: 'watch-dark' })).status).toBe(400)
    expect((await post({ ...AREA, corridor: { polyline: [[0, 0], [1, 1]], bufferMetres: 300 } })).status).toBe(400)
    expect(createCalls).toHaveLength(0)
  })

  test('says how far over the cap a pack is', async () => {
    created = { kind: 'too-large', tileCount: 90_000, estimatedBytes: 2_160_000_000 }
    const res = await post(AREA)
    expect(res.status).toBe(413)
    expect(await res.json()).toMatchObject({ tileCount: 90_000, estimatedBytes: 2_160_000_000 })
  })

  test('503s with Retry-After when the renderer is full or busy', async () => {
    created = { kind: 'full' }
    let res = await post(AREA)
    expect(res.status).toBe(503)
    expect(res.headers.get('retry-after')).toBe('3600')
    created = { kind: 'busy', retryAfter: '60' }
    res = await post(AREA)
    expect(res.headers.get('retry-after')).toBe('60')
  })

  test('needs a session, refuses scoped API tokens', async () => {
    setAuthUser(null)
    expect((await post(AREA)).status).toBe(401)
    resetAuth()
    setAuthScopes(['places:read'])
    expect((await post(AREA)).status).toBe(403)
  })

  test('allows 20 packs a day per user', async () => {
    setAuthUser({ id: 'pack-limit-user', email: 'packs@parchment.test', alias: 'packs' })
    for (let i = 0; i < 20; i++) expect((await post(AREA)).status).toBe(202)
    const res = await post(AREA)
    expect(res.status).toBe(429)
    expect(Number(res.headers.get('retry-after'))).toBeGreaterThan(0)
  })
})

describe('GET /tiles/raster/packs/:packId', () => {
  test('answers the pack’s progress', async () => {
    const res = await req(app).get(`/tiles/raster/packs/${PACK_ID}`)
    expect(res.status).toBe(200)
    expect(res.body).toEqual({ status: 'rendering', progress: 0.4, bytes: null, version: 'v1' })
  })

  test('404s an unknown pack', async () => {
    packStatus = { kind: 'not-found' }
    expect((await req(app).get(`/tiles/raster/packs/${PACK_ID}`)).status).toBe(404)
  })
})

describe('GET /tiles/raster/packs/:packId/file', () => {
  test('streams the archive and passes Range through', async () => {
    file = () => ({ kind: 'file', response: new Response('Tiles', { status: 206, headers: { 'Content-Range': 'bytes 2-6/7', 'Content-Length': '5' } }) })
    const res = await app.handle(new Request(`http://localhost/tiles/raster/packs/${PACK_ID}/file`, { headers: { Range: 'bytes=2-', 'If-Range': '"e"' } }))
    expect(res.status).toBe(206)
    expect(res.headers.get('content-range')).toBe('bytes 2-6/7')
    expect(await res.text()).toBe('Tiles')
    expect(fileCalls[0]).toEqual([PACK_ID, 'GET', { range: 'bytes=2-', ifRange: '"e"' }])
  })

  test('allows two downloads at once per session, and frees a slot when one ends', async () => {
    const url = `http://localhost/tiles/raster/packs/${PACK_ID}/file`
    const a = await app.handle(new Request(url))
    const b = await app.handle(new Request(url))
    const c = await app.handle(new Request(url))
    expect([a.status, b.status, c.status]).toEqual([200, 200, 429])
    await a.text()
    expect((await app.handle(new Request(url))).status).toBe(200)
    await b.body?.cancel()
  })

  test('404s a pack that isn’t ready', async () => {
    file = () => ({ kind: 'not-found' })
    expect((await app.handle(new Request(`http://localhost/tiles/raster/packs/${PACK_ID}/file`))).status).toBe(404)
  })
})
