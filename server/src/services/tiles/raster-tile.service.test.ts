import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'

mock.module('../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const { getRasterManifest, getRasterTile, resetRasterManifest } = await import('./raster-tile.service')

const realFetch = globalThis.fetch
const calls: string[] = []
let tileResponse: () => Response
let manifestUp = true

globalThis.fetch = mock(async (url: any) => {
  calls.push(String(url))
  if (String(url).endsWith('/manifest')) {
    if (!manifestUp) throw new Error('ECONNREFUSED')
    return Response.json({ version: 'v1', variants: ['watch-light', 'watch-dark'], background: { 'watch-light': '#f2f0eb', 'watch-dark': null } })
  }
  return tileResponse()
}) as any

afterAll(() => {
  globalThis.fetch = realFetch
})

beforeEach(() => {
  resetRasterManifest()
  calls.length = 0
  manifestUp = true
  tileResponse = () => new Response(new Uint8Array([7]), { headers: { 'content-type': 'image/webp', etag: '"e"', 'x-cache': 'MISS' } })
})

const tile = { version: 'v1', variant: 'watch-dark', scale: 2, z: 15, x: 9650, y: 12318, format: 'webp' as const }

describe('getRasterManifest', () => {
  test("adds the fixed fields to the renderer's version, variants and backgrounds", async () => {
    expect(await getRasterManifest()).toEqual({
      version: 'v1',
      variants: ['watch-light', 'watch-dark'],
      tileSize: 256,
      scales: [1, 2],
      minZoom: 0,
      maxZoom: 18,
      template: '/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp',
      background: { 'watch-light': '#f2f0eb' },
      attribution: '© OpenStreetMap contributors',
      credits: ['© OpenStreetMap contributors', '© MapTiler'],
    })
  })

  test('is null while the renderer is unreachable', async () => {
    manifestUp = false
    expect(await getRasterManifest()).toBeNull()
  })
})

describe('getRasterTile', () => {
  test('fetches the tile in the negotiated format from the renderer', async () => {
    const result = await getRasterTile(tile, 'png')
    expect(result).toMatchObject({ kind: 'tile', etag: '"e"', cache: 'MISS' })
    expect(calls.at(-1)).toBe('http://parchment-render:5002/tiles/v1/watch-dark/2/15/9650/12318.png')
  })

  test('moves an old version to the current one without rendering', async () => {
    expect(await getRasterTile({ ...tile, version: 'v0' }, 'webp')).toEqual({ kind: 'moved', location: '/tiles/raster/v1/watch-dark/2/15/9650/12318.webp' })
    expect(calls.filter((c) => c.includes('/tiles/'))).toHaveLength(0)
  })

  test("follows the renderer when it has moved to a version the cached manifest hasn't seen", async () => {
    tileResponse = () => Response.json({ current: 'v2' }, { status: 409 })
    expect(await getRasterTile(tile, 'webp')).toEqual({ kind: 'moved', location: '/tiles/raster/v2/watch-dark/2/15/9650/12318.webp' })
  })

  test('reports an unknown variant, a busy renderer and a down one', async () => {
    expect(await getRasterTile({ ...tile, variant: 'outdoors-dark' }, 'webp')).toEqual({ kind: 'not-found' })
    tileResponse = () => new Response('{}', { status: 503, headers: { 'retry-after': '2' } })
    expect(await getRasterTile(tile, 'webp')).toEqual({ kind: 'busy', retryAfter: '2' })
    tileResponse = () => new Response('', { status: 500 })
    expect(await getRasterTile(tile, 'webp')).toEqual({ kind: 'unavailable' })
  })
})
