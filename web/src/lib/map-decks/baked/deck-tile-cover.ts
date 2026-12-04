import { type Bounds } from '@/lib/map-decks/deck.types'

/** The zooms barrelman cuts deck pieces at. */
export const DECK_TILE_ZOOMS = { min: 14, max: 16 } as const

/** The deck-zoom tile, as `z/x/y`, that a detail tile's pieces come from: itself, or its ancestor past the deck zooms. */
export function deckTileOf({ z, x, y }: { z: number; x: number; y: number }): string {
  const up = Math.max(0, z - DECK_TILE_ZOOMS.max)
  return `${z - up}/${x >> up}/${y >> up}`
}

/** Whether a `z/x/y` tile's whole area is drawn by tiles `held` says are ready: itself, an ancestor, or all its descendants. */
export function coveredBy(key: string, held: (key: string) => boolean): boolean {
  if (held(key)) return true
  let [z, x, y] = key.split('/').map(Number)
  while (z > DECK_TILE_ZOOMS.min) {
    ;[z, x, y] = [z - 1, x >> 1, y >> 1]
    if (held(`${z}/${x}/${y}`)) return true
  }
  return childrenDrawn(key, held)
}

/** Whether all of a `z/x/y` tile's area is covered by descendants that `held` says are ready to draw. */
export function childrenDrawn(key: string, held: (key: string) => boolean): boolean {
  const [z, x, y] = key.split('/').map(Number)
  if (z >= DECK_TILE_ZOOMS.max) return false
  return [0, 1].every(i => [0, 1].every(j => {
    const child = `${z + 1}/${2 * x + i}/${2 * y + j}`
    return held(child) || childrenDrawn(child, held)
  }))
}

/** A tile's bounds in mercator units, from `z/x/y`. */
export function tileBounds(key: string): Bounds {
  const [z, x, y] = key.split('/').map(Number)
  const n = 2 ** z
  return { minX: x / n, minY: y / n, maxX: (x + 1) / n, maxY: (y + 1) / n }
}
