import type { Bbox } from '../geo/bbox'
import { RASTER_MAX_ZOOM, RASTER_MIN_ZOOM, type RasterFormat } from './raster-tile'

export const PACK_MAX_TILES = 60_000
export const PACK_MAX_BYTES = 1.5 * 1024 ** 3
export const PACK_SNAP_ZOOM = 12
export const PACK_DEFAULT_ZOOMS = { min: 10, max: 16 } as const
export const CORRIDOR_DEFAULT_ZOOMS = { min: 12, max: 16 } as const
/** An area smaller than this gets one more level by default (31l *What a pack is*). */
export const SMALL_AREA_KM2 = 4
export const CORRIDOR_MAX_POINTS = 10_000
export const CORRIDOR_BUFFER_RANGE = { min: 10, max: 5_000 } as const

/** Bytes a tile usually weighs, a little over the renderer's measured p50 so the estimate errs high. */
const TILE_BYTES: Record<RasterFormat, Record<number, number>> = {
  webp: { 1: 8_000, 2: 24_000 },
  png: { 1: 14_000, 2: 36_000 },
}

/** Tiles at one zoom as rows: `[y, x0, x1]`, both ends included. */
export interface PackZoom {
  z: number
  rows: [number, number, number][]
}

export type PackCover = PackZoom[]

const EARTH_CIRCUMFERENCE_M = 40_075_016.686
const MAX_LAT = 85.0511287798

const clampLat = (lat: number) => Math.max(-MAX_LAT, Math.min(MAX_LAT, lat))
const worldX = (lng: number) => (lng + 180) / 360
const worldY = (lat: number) => {
  const s = Math.sin((clampLat(lat) * Math.PI) / 180)
  return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)
}
const tileIndex = (world: number, z: number) => Math.max(0, Math.min(2 ** z - 1, Math.floor(world * 2 ** z)))

export function validBounds(b: Bbox): boolean {
  return [b.west, b.south, b.east, b.north].every(Number.isFinite)
    && b.west >= -180 && b.east <= 180 && b.west < b.east
    && b.south >= -90 && b.north <= 90 && b.south < b.north
}

export function areaKm2(b: Bbox): number {
  const rad = Math.PI / 180
  const r = 6_371.0088
  return r * r * Math.abs(Math.sin(b.north * rad) - Math.sin(b.south * rad)) * Math.abs(b.east - b.west) * rad
}

/** The default zoom range for an area: z10–z16, to z17 under 4 km². */
export function areaZooms(b: Bbox): { min: number; max: number } {
  return { min: PACK_DEFAULT_ZOOMS.min, max: areaKm2(b) < SMALL_AREA_KM2 ? 17 : PACK_DEFAULT_ZOOMS.max }
}

/**
 * Every tile over `bounds` snapped out to whole z12 tiles, so watches saving nearby areas share packs. Levels under
 * z12 take the tiles holding that snapped rectangle.
 */
export function boundsCover(bounds: Bbox, minZoom: number, maxZoom: number): PackCover {
  const x0 = tileIndex(worldX(bounds.west), PACK_SNAP_ZOOM)
  const x1 = tileIndex(worldX(bounds.east), PACK_SNAP_ZOOM)
  const y0 = tileIndex(worldY(bounds.north), PACK_SNAP_ZOOM)
  const y1 = tileIndex(worldY(bounds.south), PACK_SNAP_ZOOM)
  const cover: PackCover = []
  for (let z = minZoom; z <= maxZoom; z++) {
    const shift = z - PACK_SNAP_ZOOM
    const lo = (v: number) => (shift >= 0 ? v * 2 ** shift : Math.floor(v / 2 ** -shift))
    const hi = (v: number) => (shift >= 0 ? (v + 1) * 2 ** shift - 1 : Math.floor(v / 2 ** -shift))
    const rows: PackZoom['rows'] = []
    for (let y = lo(y0); y <= hi(y1); y++) rows.push([y, lo(x0), hi(x1)])
    cover.push({ z, rows })
  }
  return cover
}

/**
 * Every tile within `bufferMetres` of the line, per zoom. Each vertex and each step along a segment marks the tiles
 * under a square of the buffer's size, so the cover errs a little wide at the corners rather than leaving gaps.
 */
export function corridorCover(line: [number, number][], bufferMetres: number, minZoom: number, maxZoom: number, limit = Infinity): PackCover | null {
  const points = line.map(([lng, lat]) => ({ x: worldX(lng), y: worldY(lat), lat: clampLat(lat) }))
  const cover: PackCover = []
  let total = 0
  for (let z = minZoom; z <= maxZoom; z++) {
    const n = 2 ** z
    const byRow = new Map<number, Set<number>>()
    const mark = (x: number, y: number, lat: number) => {
      const r = bufferMetres / (EARTH_CIRCUMFERENCE_M * Math.cos((lat * Math.PI) / 180))
      for (let ty = tileIndex(y - r, z); ty <= tileIndex(y + r, z); ty++) {
        let row = byRow.get(ty)
        if (!row) byRow.set(ty, (row = new Set()))
        for (let tx = tileIndex(x - r, z); tx <= tileIndex(x + r, z); tx++) {
          if (row.has(tx)) continue
          row.add(tx)
          total++
        }
      }
      return total <= limit
    }
    for (let i = 0; i < points.length; i++) {
      const a = points[i]
      if (!mark(a.x, a.y, a.lat)) return null
      const b = points[i + 1]
      if (!b) continue
      const span = Math.max(Math.abs(b.x - a.x), Math.abs(b.y - a.y)) * n
      const steps = Math.ceil(span * 2)
      for (let s = 1; s < steps; s++) {
        const t = s / steps
        if (!mark(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.lat + (b.lat - a.lat) * t)) return null
      }
    }
    cover.push({ z, rows: [...byRow.entries()].sort(([a], [b]) => a - b).flatMap(([y, xs]) => toRuns(y, xs)) })
  }
  return cover
}

function toRuns(y: number, xs: Set<number>): [number, number, number][] {
  const sorted = [...xs].sort((a, b) => a - b)
  const runs: [number, number, number][] = []
  for (const x of sorted) {
    const last = runs.at(-1)
    if (last && last[2] === x - 1) last[2] = x
    else runs.push([y, x, x])
  }
  return runs
}

export function coverTileCount(cover: PackCover): number {
  return cover.reduce((sum, { rows }) => sum + rows.reduce((n, [, x0, x1]) => n + x1 - x0 + 1, 0), 0)
}

export function estimatePackBytes(tiles: number, format: RasterFormat, scale: number): number {
  return tiles * (TILE_BYTES[format][scale] ?? TILE_BYTES[format][2])
}

export type PackShape =
  | { kind: 'bounds'; bounds: Bbox }
  | { kind: 'corridor'; line: [number, number][]; bufferMetres: number }

export interface PackRequest {
  shape: PackShape
  scale: number
  format: RasterFormat
  minZoom?: number
  maxZoom?: number
}

export type PackPlan =
  | { ok: true; cover: PackCover; minZoom: number; maxZoom: number; tileCount: number; estimatedBytes: number }
  | { ok: false; reason: 'invalid' | 'tooLarge'; tileCount?: number; estimatedBytes?: number }

/** The tiles a pack request names, its zoom range filled in, or why it can't be made. */
export function planPack(request: PackRequest): PackPlan {
  const { shape } = request
  if (shape.kind === 'bounds' && !validBounds(shape.bounds)) return { ok: false, reason: 'invalid' }
  if (shape.kind === 'corridor') {
    const { line, bufferMetres } = shape
    if (line.length < 2 || line.length > CORRIDOR_MAX_POINTS) return { ok: false, reason: 'invalid' }
    if (line.some(([lng, lat]) => !Number.isFinite(lng) || !Number.isFinite(lat) || Math.abs(lng) > 180 || Math.abs(lat) > 90)) return { ok: false, reason: 'invalid' }
    if (!(bufferMetres >= CORRIDOR_BUFFER_RANGE.min && bufferMetres <= CORRIDOR_BUFFER_RANGE.max)) return { ok: false, reason: 'invalid' }
  }
  const defaults = shape.kind === 'bounds' ? areaZooms(shape.bounds) : CORRIDOR_DEFAULT_ZOOMS
  const minZoom = request.minZoom ?? defaults.min
  const maxZoom = request.maxZoom ?? Math.max(defaults.max, minZoom)
  if (!Number.isInteger(minZoom) || !Number.isInteger(maxZoom) || minZoom < RASTER_MIN_ZOOM || maxZoom > RASTER_MAX_ZOOM || minZoom > maxZoom) {
    return { ok: false, reason: 'invalid' }
  }
  if (shape.kind === 'bounds') {
    const snapped = boundsCover(shape.bounds, maxZoom, maxZoom)
    const deepest = coverTileCount(snapped)
    if (deepest > PACK_MAX_TILES) return { ok: false, reason: 'tooLarge', tileCount: deepest, estimatedBytes: estimatePackBytes(deepest, request.format, request.scale) }
  }
  const cover = shape.kind === 'bounds'
    ? boundsCover(shape.bounds, minZoom, maxZoom)
    : corridorCover(shape.line, shape.bufferMetres, minZoom, maxZoom, PACK_MAX_TILES)
  if (!cover) return { ok: false, reason: 'tooLarge' }
  const tileCount = coverTileCount(cover)
  const estimatedBytes = estimatePackBytes(tileCount, request.format, request.scale)
  if (tileCount > PACK_MAX_TILES || estimatedBytes > PACK_MAX_BYTES) return { ok: false, reason: 'tooLarge', tileCount, estimatedBytes }
  return { ok: true, cover, minZoom, maxZoom, tileCount, estimatedBytes }
}
