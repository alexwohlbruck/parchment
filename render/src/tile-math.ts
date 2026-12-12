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

/** A square of tiles rendered in one pass, so labels across its inner seams match. */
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
  /** Points per tile point: 2 below zoom 1, where the engine can't zoom out far enough. */
  factor: number
}

export function isTile({ z, x, y }: Tile): boolean {
  const n = 2 ** z
  return [z, x, y].every(Number.isInteger) && z >= 0 && z <= MAX_ZOOM && x >= 0 && y >= 0 && x < n && y < n
}

export function metatileOf({ z, x, y }: Tile, size: number): Metatile {
  const span = Math.min(size, 2 ** z)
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

/**
 * The engine's 512-point world tile at zoom z − 1 is one 256-point tile at z. `buffer` points of map are rendered
 * around the metatile and cropped off, so a label on the outer edge is placed with its neighbours in view.
 */
export function renderView(meta: Metatile, buffer: number): RenderView {
  const zoom = Math.max(meta.z - 1, 0)
  const factor = 2 ** (zoom - (meta.z - 1))
  const side = (meta.size * TILE_POINTS + 2 * buffer) * factor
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
export function cropOf(tile: Tile, meta: Metatile, buffer: number, factor: number, ratio: number) {
  const size = TILE_POINTS * factor * ratio
  return {
    left: (buffer * factor * ratio) + (tile.x - meta.x0) * size,
    top: (buffer * factor * ratio) + (tile.y - meta.y0) * size,
    width: size,
    height: size,
  }
}

export function tileKey(version: string, variant: string, scale: number, tile: Tile, format: Format): string {
  return `${version}/${variant}/${scale}/${tile.z}/${tile.x}/${tile.y}.${format}`
}
