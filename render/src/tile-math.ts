export const MAX_ZOOM = 18
export const TILE_POINTS = 256
export const SCALES = [1, 2] as const
export const FORMATS = ['webp', 'png'] as const

export type Format = (typeof FORMATS)[number]

export interface Tile {
  z: number
  x: number
  y: number
}

/** The engine draws a 512-point tile at zoom z − 1, which is 2 × 2 of our 256-point tiles. */
export const METATILE = 2

/** One engine tile: rendered in one pass, and the unit `symbol-avoid-edges` keeps labels inside. */
export interface Metatile {
  z: number
  x0: number
  y0: number
  size: number
}

export interface RenderView {
  zoom: number
  center: [number, number]
  width: number
  height: number
  /** Engine points per tile point: 2 at zoom 0, which would need engine zoom −1. */
  factor: number
}

export function isTile({ z, x, y }: Tile): boolean {
  const n = 2 ** z
  return [z, x, y].every(Number.isInteger) && z >= 0 && z <= MAX_ZOOM && x >= 0 && y >= 0 && x < n && y < n
}

export function metatileOf({ z, x, y }: Tile): Metatile {
  const span = Math.min(METATILE, 2 ** z)
  return { z, x0: Math.floor(x / span) * span, y0: Math.floor(y / span) * span, size: span }
}

export function metatileTiles({ z, x0, y0, size }: Metatile): Tile[] {
  const tiles: Tile[] = []
  for (let dy = 0; dy < size; dy++) for (let dx = 0; dx < size; dx++) tiles.push({ z, x: x0 + dx, y: y0 + dy })
  return tiles
}

const x2lon = (x: number, z: number) => (x / 2 ** z) * 360 - 180
const y2lat = (y: number, z: number) => {
  const n = Math.PI - (2 * Math.PI * y) / 2 ** z
  return (180 / Math.PI) * Math.atan(0.5 * (Math.exp(n) - Math.exp(-n)))
}

export function renderView(meta: Metatile): RenderView {
  const zoom = Math.max(meta.z - 1, 0)
  const factor = 2 ** (zoom - (meta.z - 1))
  const side = meta.size * TILE_POINTS * factor
  const mid = meta.size / 2
  return {
    zoom,
    center: [x2lon(meta.x0 + mid, meta.z), y2lat(meta.y0 + mid, meta.z)],
    width: side,
    height: side,
    factor,
  }
}

/** Where `tile` sits in the rendered image, in pixels at `ratio`. */
export function cropOf(tile: Tile, meta: Metatile, factor: number, ratio: number) {
  const size = TILE_POINTS * factor * ratio
  return {
    left: (tile.x - meta.x0) * size,
    top: (tile.y - meta.y0) * size,
    width: size,
    height: size,
  }
}

export function tileKey(version: string, variant: string, scale: number, tile: Tile, format: Format): string {
  return `${version}/${variant}/${scale}/${tile.z}/${tile.x}/${tile.y}.${format}`
}
