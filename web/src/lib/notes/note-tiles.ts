/**
 * Grid-based tile size in degrees. We divide the world into fixed tiles
 * and track which tiles have been loaded.
 */
const TILE_SIZE = 0.5 // degrees

export interface Bbox {
  west: number
  south: number
  east: number
  north: number
}

export function parseBbox(bbox: string): Bbox {
  const [west, south, east, north] = bbox.split(',').map(Number)
  return { west, south, east, north }
}

export function bboxToString(bbox: Bbox): string {
  return `${bbox.west},${bbox.south},${bbox.east},${bbox.north}`
}

/** Get all tile keys that overlap a bbox */
export function getTilesForBbox(bbox: Bbox): string[] {
  const tiles: string[] = []
  const minTx = Math.floor(bbox.west / TILE_SIZE)
  const maxTx = Math.floor(bbox.east / TILE_SIZE)
  const minTy = Math.floor(bbox.south / TILE_SIZE)
  const maxTy = Math.floor(bbox.north / TILE_SIZE)
  for (let tx = minTx; tx <= maxTx; tx++) {
    for (let ty = minTy; ty <= maxTy; ty++) {
      tiles.push(`${tx}:${ty}`)
    }
  }
  return tiles
}

/** Get the bbox for a single tile key */
export function tileToBbox(tile: string): Bbox {
  const [tx, ty] = tile.split(':').map(Number)
  return {
    west: tx * TILE_SIZE,
    south: ty * TILE_SIZE,
    east: (tx + 1) * TILE_SIZE,
    north: (ty + 1) * TILE_SIZE,
  }
}
