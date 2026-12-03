import { type MeshBuffers } from '@/lib/map-decks/mesh-program'
import { MeshShadow } from '@/lib/map-decks/mesh-shadow'
import { standing } from '@/lib/map-decks/deck-surface'
import { type Point, type Bounds } from '@/lib/map-decks/deck.types'
import { type BakedMesh } from '@/lib/map-decks/baked/mesh-file'

export type Stand = NonNullable<ReturnType<typeof standing>>

export type Part = { data: Pick<BakedMesh, 'origin' | 'ranges' | 'stands' | 'under' | 'tracks'>; buffers: MeshBuffers; shadow: MeshShadow; bytes: number; bounds: Bounds | null; /** Where its vertices lie, for leaving it undrawn out of sight; null draws it always. */ extent: Bounds | null }

/** Metres a deck may stand over the ground. */
export const DECK_REACH = 150

/** Where a mesh's vertices lie on the map, from positions about its origin. */
export function extentOf(position: ArrayLike<number>, origin: Point): Bounds {
  let [minX, minY, maxX, maxY] = [Infinity, Infinity, -Infinity, -Infinity]
  for (let i = 0; i < position.length; i += 3) {
    const [x, y] = [position[i], position[i + 1]]
    if (x < minX) minX = x
    if (x > maxX) maxX = x
    if (y < minY) minY = y
    if (y > maxY) maxY = y
  }
  return { minX: origin[0] + minX, minY: origin[1] + minY, maxX: origin[0] + maxX, maxY: origin[1] + maxY }
}

/** The bounds of every surface a mesh's decks stand on, or null where one has none and so cannot be skipped. */
/** Mercator units per cell of the parts' grid, about 300 m; `PART_ROW` cells to a row, more than the world holds. */
export const PART_CELL = 2 ** -17

export const PART_ROW = 2 ** 18

export const NONE: Array<[string, Part]> = []

export function standBounds(stands: BakedMesh['stands']): Bounds | null {
  if (!stands.length || stands.some(s => !s.surface.bounds)) return stands.length ? null : { minX: 1, minY: 1, maxX: 0, maxY: 0 }
  const all = stands.map(s => s.surface.bounds!)
  return { minX: Math.min(...all.map(b => b.minX)), minY: Math.min(...all.map(b => b.minY)), maxX: Math.max(...all.map(b => b.maxX)), maxY: Math.max(...all.map(b => b.maxY)) }
}

/** How far a point lies outside bounds, in mercator units: zero inside. */
export const distanceOutside = (b: Bounds, [x, y]: Point) => Math.hypot(Math.max(b.minX - x, 0, x - b.maxX), Math.max(b.minY - y, 0, y - b.maxY))
