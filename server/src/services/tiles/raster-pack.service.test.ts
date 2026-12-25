import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'

mock.module('../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

let manifest: { version: string; variants: string[]; scales: number[] } | null = { version: 'v1', variants: ['watch-light', 'watch-dark'], scales: [1, 2] }
mock.module('./raster-tile.service', () => ({ getRasterManifest: async () => manifest }))

const { createRasterPack, getRasterPack, getRasterPackFile } = await import('./raster-pack.service')

const PACK_ID = 'b'.repeat(32)
const realFetch = globalThis.fetch
const calls: { url: string; init?: RequestInit }[] = []
let answer: () => Response

globalThis.fetch = mock(async (url: any, init?: RequestInit) => {
  calls.push({ url: String(url), init })
  return answer()
}) as any

afterAll(() => {
  globalThis.fetch = realFetch
})

beforeEach(() => {
  manifest = { version: 'v1', variants: ['watch-light', 'watch-dark'], scales: [1, 2] }
  calls.length = 0
  answer = () => Response.json({ id: PACK_ID, status: 'queued' }, { status: 202 })
})

const AREA = { shape: { kind: 'bounds' as const, bounds: { west: -80.86, south: 35.21, east: -80.83, north: 35.24 } }, variant: 'watch-dark', scale: 2, format: 'webp' as const }

describe('createRasterPack', () => {
  test('sends the planned cover under the current version to the renderer', async () => {
    const result = await createRasterPack(AREA)
    expect(result).toMatchObject({ kind: 'created', packId: PACK_ID })
    const sent = JSON.parse(String(calls[0].init!.body))
    expect(calls[0].url).toEndWith('/packs')
    expect(sent.spec).toMatchObject({ version: 'v1', variant: 'watch-dark', scale: 2, format: 'webp' })
    expect(sent.spec.cover.map((z: { z: number }) => z.z)).toEqual([10, 11, 12, 13, 14, 15, 16])
    expect(result.kind === 'created' && sent.estimatedBytes).toBe(result.kind === 'created' && result.estimatedBytes)
  })

  test('refuses an unknown variant or scale without asking the renderer', async () => {
    expect(await createRasterPack({ ...AREA, variant: 'outdoors-dark' })).toEqual({ kind: 'invalid' })
    expect(await createRasterPack({ ...AREA, scale: 3 })).toEqual({ kind: 'invalid' })
    expect(calls).toHaveLength(0)
  })

  test('says too large before asking the renderer', async () => {
    const result = await createRasterPack({ ...AREA, shape: { kind: 'bounds', bounds: { west: -82, south: 34, east: -79, north: 36.5 } }, maxZoom: 18 })
    expect(result.kind).toBe('too-large')
    expect(calls).toHaveLength(0)
  })

  test('maps the renderer’s full, busy and down answers', async () => {
    answer = () => Response.json({}, { status: 507 })
    expect(await createRasterPack(AREA)).toEqual({ kind: 'full' })
    answer = () => Response.json({}, { status: 503, headers: { 'retry-after': '60' } })
    expect(await createRasterPack(AREA)).toEqual({ kind: 'busy', retryAfter: '60' })
    manifest = null
    expect(await createRasterPack(AREA)).toEqual({ kind: 'unavailable' })
  })
})

describe('getRasterPack', () => {
  test('passes the renderer’s status on, without its internal fields', async () => {
    answer = () => Response.json({ id: PACK_ID, status: 'ready', progress: 1, bytes: 1234, version: 'v1', tileCount: 9 })
    expect(await getRasterPack(PACK_ID)).toEqual({ kind: 'pack', pack: { status: 'ready', progress: 1, bytes: 1234, version: 'v1' } })
  })

  test('never asks the renderer about an id that isn’t one', async () => {
    expect(await getRasterPack('../health')).toEqual({ kind: 'not-found' })
    expect(calls).toHaveLength(0)
  })
})

describe('getRasterPackFile', () => {
  test('forwards Range and If-Range, and keeps only the headers a download needs', async () => {
    answer = () => new Response('les', { status: 206, headers: { 'content-range': 'bytes 4-6/7', 'content-length': '3', etag: '"e"', 'x-internal': '1' } })
    const result = await getRasterPackFile(PACK_ID, 'GET', { range: 'bytes=4-', ifRange: '"e"' })
    expect(calls[0].init!.headers).toEqual({ Range: 'bytes=4-', 'If-Range': '"e"' })
    if (result.kind !== 'file') throw new Error(result.kind)
    expect(result.response.status).toBe(206)
    expect(result.response.headers.get('content-range')).toBe('bytes 4-6/7')
    expect(result.response.headers.get('x-internal')).toBeNull()
    expect(await result.response.text()).toBe('les')
  })

  test('a pack not ready is not found', async () => {
    answer = () => Response.json({ error: 'No ready pack' }, { status: 404 })
    expect(await getRasterPackFile(PACK_ID, 'GET', {})).toEqual({ kind: 'not-found' })
  })
})
