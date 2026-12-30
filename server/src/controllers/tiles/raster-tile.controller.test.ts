import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'
import { authMockModule, resetAuth, setAuthScopes, setAuthUser } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import type { RasterTileResult } from '../../services/tiles/raster-tile.service'

const MANIFEST = {
  version: 'a1b2c3d4e5f6',
  variants: ['watch-light', 'watch-dark'],
  tileSize: 256,
  scales: [1, 2],
  minZoom: 0,
  maxZoom: 18,
  template: '/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp',
  background: { 'watch-light': '#f2f0eb', 'watch-dark': '#202734' },
  attribution: '© OpenStreetMap contributors',
  credits: ['© OpenStreetMap contributors', '© MapTiler'],
}

let manifest: typeof MANIFEST | null = MANIFEST
let result: RasterTileResult = { kind: 'tile', data: new Uint8Array([1, 2, 3]).buffer, etag: '"abc"', contentType: 'image/webp', cache: 'HIT' }
const tileCalls: unknown[][] = []

mock.module('../../middleware/auth.middleware', () => authMockModule())
mock.module('../../services/tiles/raster-tile.service', () => ({
  getRasterManifest: async () => manifest,
  getRasterTile: async (...args: unknown[]) => {
    tileCalls.push(args)
    return result
  },
}))

const controller = (await import('./raster-tile.controller')).default
const app = createTestApp(controller)
const TILE = '/tiles/raster/a1b2c3d4e5f6/watch-dark/2/15/9650/12318.webp'

beforeEach(() => {
  resetAuth()
  manifest = MANIFEST
  result = { kind: 'tile', data: new Uint8Array([1, 2, 3]).buffer, etag: '"abc"', contentType: 'image/webp', cache: 'HIT' }
  tileCalls.length = 0
})

afterAll(() => resetAuth())

describe('GET /tiles/raster/manifest', () => {
  test('answers a session with the manifest the watches read', async () => {
    const res = await req(app).get('/tiles/raster/manifest')
    expect(res.status).toBe(200)
    expect(res.body).toEqual(MANIFEST)
  })

  test('needs a session, and refuses scoped API tokens', async () => {
    setAuthUser(null)
    expect((await req(app).get('/tiles/raster/manifest')).status).toBe(401)
    resetAuth()
    setAuthScopes(['places:read'])
    expect((await req(app).get('/tiles/raster/manifest')).status).toBe(403)
  })

  test('503s with Retry-After while the renderer is down', async () => {
    manifest = null
    const res = await req(app).get('/tiles/raster/manifest')
    expect(res.status).toBe(503)
    expect(res.headers.get('retry-after')).toBe('30')
  })
})

describe('GET /tiles/raster/:version/:variant/:scale/:z/:x/:y', () => {
  test('serves an immutable tile with its ETag', async () => {
    const res = await app.handle(new Request(`http://localhost${TILE}`, { headers: { Accept: 'image/webp,image/png' } }))
    expect(res.status).toBe(200)
    expect(res.headers.get('content-type')).toBe('image/webp')
    expect(res.headers.get('cache-control')).toBe('private, max-age=2592000, immutable')
    expect(res.headers.get('etag')).toBe('"abc"')
    expect(res.headers.get('vary')).toBe('Accept')
    expect(new Uint8Array(await res.arrayBuffer())).toEqual(new Uint8Array([1, 2, 3]))
    expect(tileCalls[0]).toEqual([{ version: 'a1b2c3d4e5f6', variant: 'watch-dark', scale: 2, z: 15, x: 9650, y: 12318, format: 'webp' }, 'webp', undefined])
  })

  test('asks for PNG when the client cannot read WebP, and passes If-None-Match through', async () => {
    result = { kind: 'not-modified', etag: '"abc"' }
    const res = await app.handle(new Request(`http://localhost${TILE}`, { headers: { Accept: 'image/png', 'If-None-Match': '"abc"' } }))
    expect(res.status).toBe(304)
    expect(tileCalls[0].slice(1)).toEqual(['png', '"abc"'])
  })

  test('redirects an old version to the current one', async () => {
    result = { kind: 'moved', location: '/tiles/raster/ffffffffffff/watch-dark/2/15/9650/12318.webp' }
    const res = await app.handle(new Request(`http://localhost${TILE}`))
    expect(res.status).toBe(301)
    expect(res.headers.get('location')).toBe('/tiles/raster/ffffffffffff/watch-dark/2/15/9650/12318.webp')
  })

  test.each([
    '/tiles/raster/a1b2c3d4e5f6/watch-dark/3/15/9650/12318.webp',
    '/tiles/raster/a1b2c3d4e5f6/watch-dark/2/19/9650/12318.webp',
    '/tiles/raster/a1b2c3d4e5f6/watch-dark/2/2/9/0.webp',
    '/tiles/raster/a1b2c3d4e5f6/watch-dark/2/15/9650/12318.jpg',
  ])('404s %s without calling the renderer', async (path) => {
    expect((await req(app).get(path)).status).toBe(404)
    expect(tileCalls).toHaveLength(0)
  })

  test('needs a session, and refuses scoped API tokens', async () => {
    setAuthUser(null)
    expect((await req(app).get(TILE)).status).toBe(401)
    resetAuth()
    setAuthScopes(['places:read'])
    expect((await req(app).get(TILE)).status).toBe(403)
    expect(tileCalls).toHaveLength(0)
  })

  test('passes the renderer being busy or down on as 503 with Retry-After', async () => {
    result = { kind: 'busy', retryAfter: '2' }
    const busy = await req(app).get(TILE)
    expect(busy.status).toBe(503)
    expect(busy.headers.get('retry-after')).toBe('2')
    result = { kind: 'unavailable' }
    expect((await req(app).get(TILE)).status).toBe(503)
  })

  // Last: it spends the test session's whole budget.
  test('429s past the session budget, with Retry-After', async () => {
    let last: Response | null = null
    for (let i = 0; i <= 1_200; i++) last = await app.handle(new Request(`http://localhost${TILE}`))
    expect(last!.status).toBe(429)
    expect(Number(last!.headers.get('retry-after'))).toBeGreaterThan(0)
  })
})
