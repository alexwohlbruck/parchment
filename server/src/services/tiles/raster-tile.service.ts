/**
 * The watch map's raster tiles (spec 31i), drawn by the internal `parchment-render` service from our MapLibre
 * Native fork. This side owns the public shape: the manifest, versioning and format negotiation.
 */
import { logWarn } from '../../lib/logger'
import {
  RASTER_MAX_ZOOM,
  RASTER_MIN_ZOOM,
  RASTER_SCALES,
  RASTER_TEMPLATE,
  RASTER_TILE_SIZE,
  rasterTilePath,
  type RasterFormat,
  type RasterTile,
} from '../../lib/tiles/raster-tile'
import type { RasterManifest } from '../../types/raster-tile.types'

const RENDER_HOST = () => process.env.RENDER_HOST || 'http://parchment-render:5002'
const MANIFEST_TTL_MS = 30_000
const TILE_TIMEOUT_MS = 20_000
export const RASTER_ATTRIBUTION = '© OpenStreetMap contributors'
/** OpenStreetMap for the data, MapTiler for the cartography the watch styles derive from. */
export const RASTER_CREDITS = [RASTER_ATTRIBUTION, '© MapTiler']

interface RenderManifest {
  version: string
  variants: string[]
  background: Record<string, string | null>
}

let cached: { at: number; manifest: RenderManifest } | null = null

/** Forgets the cached manifest; for tests. */
export function resetRasterManifest() {
  cached = null
}

async function renderManifest(): Promise<RenderManifest | null> {
  if (cached && Date.now() - cached.at < MANIFEST_TTL_MS) return cached.manifest
  try {
    const res = await fetch(`${RENDER_HOST()}/manifest`, { signal: AbortSignal.timeout(5_000) })
    if (!res.ok) throw new Error(`render manifest ${res.status}`)
    cached = { at: Date.now(), manifest: (await res.json()) as RenderManifest }
  } catch (err) {
    logWarn('Raster manifest unavailable', err)
  }
  return cached?.manifest ?? null
}

export async function getRasterManifest(): Promise<RasterManifest | null> {
  const manifest = await renderManifest()
  if (!manifest) return null
  return {
    version: manifest.version,
    variants: manifest.variants,
    tileSize: RASTER_TILE_SIZE,
    scales: [...RASTER_SCALES],
    minZoom: RASTER_MIN_ZOOM,
    maxZoom: RASTER_MAX_ZOOM,
    template: RASTER_TEMPLATE,
    background: Object.fromEntries(Object.entries(manifest.background).filter((entry): entry is [string, string] => !!entry[1])),
    attribution: RASTER_ATTRIBUTION,
    credits: RASTER_CREDITS,
  }
}

export type RasterTileResult =
  | { kind: 'tile'; data: ArrayBuffer; etag: string; contentType: string; cache: string | null }
  | { kind: 'not-modified'; etag: string }
  /** An old or unknown version: the same tile under the current one. */
  | { kind: 'moved'; location: string }
  | { kind: 'not-found' }
  | { kind: 'busy'; retryAfter: string }
  | { kind: 'unavailable' }

export async function getRasterTile(tile: RasterTile, format: RasterFormat, ifNoneMatch?: string | null): Promise<RasterTileResult> {
  const manifest = await renderManifest()
  if (!manifest) return { kind: 'unavailable' }
  if (!manifest.variants.includes(tile.variant)) return { kind: 'not-found' }
  if (tile.version !== manifest.version) return { kind: 'moved', location: rasterTilePath({ ...tile, version: manifest.version }, tile.format) }

  let res: Response
  try {
    res = await fetch(`${RENDER_HOST()}${rasterTilePath(tile, format).replace('/tiles/raster', '/tiles')}`, {
      headers: ifNoneMatch ? { 'If-None-Match': ifNoneMatch } : {},
      signal: AbortSignal.timeout(TILE_TIMEOUT_MS),
    })
  } catch (err) {
    logWarn('Raster render request failed', err)
    return { kind: 'unavailable' }
  }
  const etag = res.headers.get('etag') ?? ''
  if (res.status === 200) {
    return { kind: 'tile', data: await res.arrayBuffer(), etag, contentType: res.headers.get('content-type') ?? `image/${format}`, cache: res.headers.get('x-cache') }
  }
  if (res.status === 304) return { kind: 'not-modified', etag }
  if (res.status === 409) {
    cached = null
    const current = ((await res.json().catch(() => ({}))) as { current?: string }).current
    return current ? { kind: 'moved', location: rasterTilePath({ ...tile, version: current }, tile.format) } : { kind: 'unavailable' }
  }
  if (res.status === 404) return { kind: 'not-found' }
  if (res.status === 503 && res.headers.get('retry-after')) return { kind: 'busy', retryAfter: res.headers.get('retry-after')! }
  logWarn(`Raster render answered ${res.status}`)
  return { kind: 'unavailable' }
}
