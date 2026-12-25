/**
 * Offline packs for the watch map (spec 31l). This side plans the tiles and enforces the limits; `parchment-render`
 * renders them at low priority, pins them in its cache and streams the PMTiles archive.
 */
import { logWarn } from '../../lib/logger'
import { planPack, type PackRequest } from '../../lib/tiles/raster-pack'
import type { RasterPackInfo } from '../../types/raster-tile.types'
import { getRasterManifest } from './raster-tile.service'

const RENDER_HOST = () => process.env.RENDER_HOST || 'http://parchment-render:5002'
const PACK_ID = /^[0-9a-f]{32}$/

export type CreatePackResult =
  | { kind: 'created'; packId: string; tileCount: number; estimatedBytes: number }
  | { kind: 'invalid' }
  | { kind: 'too-large'; tileCount?: number; estimatedBytes?: number }
  | { kind: 'full' }
  | { kind: 'busy'; retryAfter: string }
  | { kind: 'unavailable' }

export async function createRasterPack(request: PackRequest & { variant: string }): Promise<CreatePackResult> {
  const manifest = await getRasterManifest()
  if (!manifest) return { kind: 'unavailable' }
  if (!manifest.variants.includes(request.variant) || !manifest.scales.includes(request.scale)) return { kind: 'invalid' }
  const plan = planPack(request)
  if (!plan.ok) return plan.reason === 'invalid' ? { kind: 'invalid' } : { kind: 'too-large', tileCount: plan.tileCount, estimatedBytes: plan.estimatedBytes }

  const spec = { version: manifest.version, variant: request.variant, scale: request.scale, format: request.format, cover: plan.cover }
  let res: Response
  try {
    res = await fetch(`${RENDER_HOST()}/packs`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ spec, estimatedBytes: plan.estimatedBytes }),
      signal: AbortSignal.timeout(10_000),
    })
  } catch (err) {
    logWarn('Pack request to the renderer failed', err)
    return { kind: 'unavailable' }
  }
  if (res.status === 202) {
    const info = (await res.json()) as { id: string }
    return { kind: 'created', packId: info.id, tileCount: plan.tileCount, estimatedBytes: plan.estimatedBytes }
  }
  if (res.status === 507) return { kind: 'full' }
  if (res.status === 503) return { kind: 'busy', retryAfter: res.headers.get('retry-after') ?? '60' }
  logWarn(`Renderer answered a pack with ${res.status}`)
  return { kind: 'unavailable' }
}

export type PackStatusResult = { kind: 'pack'; pack: RasterPackInfo } | { kind: 'not-found' } | { kind: 'unavailable' }

export async function getRasterPack(packId: string): Promise<PackStatusResult> {
  if (!PACK_ID.test(packId)) return { kind: 'not-found' }
  try {
    const res = await fetch(`${RENDER_HOST()}/packs/${packId}`, { signal: AbortSignal.timeout(5_000) })
    if (res.status === 404) return { kind: 'not-found' }
    if (!res.ok) return { kind: 'unavailable' }
    const { status, progress, bytes, version } = (await res.json()) as RasterPackInfo
    return { kind: 'pack', pack: { status, progress, bytes, version } }
  } catch (err) {
    logWarn('Pack status from the renderer failed', err)
    return { kind: 'unavailable' }
  }
}

export type PackFileResult = { kind: 'file'; response: Response } | { kind: 'not-found' } | { kind: 'unavailable' }

const PASSED_HEADERS = ['content-type', 'content-length', 'content-range', 'accept-ranges', 'etag']

/** The archive straight from the renderer, `Range` and `If-Range` passed through so a download can resume. */
export async function getRasterPackFile(packId: string, method: 'GET' | 'HEAD', headers: { range?: string; ifRange?: string }): Promise<PackFileResult> {
  if (!PACK_ID.test(packId)) return { kind: 'not-found' }
  let res: Response
  try {
    res = await fetch(`${RENDER_HOST()}/packs/${packId}/file`, {
      method,
      headers: { ...(headers.range ? { Range: headers.range } : {}), ...(headers.ifRange ? { 'If-Range': headers.ifRange } : {}) },
    })
  } catch (err) {
    logWarn('Pack download from the renderer failed', err)
    return { kind: 'unavailable' }
  }
  if (res.status === 404) return { kind: 'not-found' }
  if (![200, 206, 416].includes(res.status)) return { kind: 'unavailable' }
  const out = new Headers({ 'Cache-Control': 'private, no-cache' })
  for (const name of PASSED_HEADERS) {
    const value = res.headers.get(name)
    if (value) out.set(name, value)
  }
  return { kind: 'file', response: new Response(method === 'HEAD' ? null : res.body, { status: res.status, headers: out }) }
}
