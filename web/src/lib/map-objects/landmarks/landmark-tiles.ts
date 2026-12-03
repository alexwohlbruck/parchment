import { type ElevationGround } from '@/lib/map-objects/landmarks/landmark-ground'
import { insideFootprint, polygonRings, type Landmark } from '@/lib/map-objects/landmarks/landmarks'
import { type Coverage } from '@/lib/map-objects/landmarks/landmark-coverage'
import { type Bounds } from '@/lib/map-objects/tile-lines'
import { type Anchor } from '@/lib/map/rendering/matrix'

/** Fills kept carved for landmarks no longer drawn, the longest gone dropped first. */
const REMEMBERED_FILLS = 64

export type Placement = Landmark & {
  placed: Anchor
  /** Metres up the map its origin is drawn: the ground it was set on, plus its elevation. */
  origin: number
  /** The drawn ground over its placed origin, per grid point, in model units; see GROUND. */
  ground: Float32Array
  /** How its elevation changes the ground it meets; see GROUND. */
  elevated: ElevationGround
  /** Whether it is close enough for its detail model; see `drawnModel`. */
  detailed: boolean
  /** `entrances`, flattened for the glow's uniform array. */
  doors: Float32Array
}

export type Reach = { p: Placement; coverage: Coverage; reach: number; k: number; id: string }

/** What a building piece's verdict depends on: the placement's model and where and how it stands. */
export const placementKey = (p: Pick<Landmark, 'id' | 'model' | 'lng' | 'lat' | 'bearing' | 'scale'>) => `${p.id}@${p.model},${p.lng},${p.lat},${p.bearing},${p.scale}`

/** Every drawn fill, and the most recently drawn of the rest; the drawn go last, so they are the last to be dropped. */
export function rememberedFills<T>(fills: Map<string, T>, drawn: Set<string>): Map<string, T> {
  const gone = [...fills].filter(([key]) => !drawn.has(key)).slice(-REMEMBERED_FILLS)
  return new Map([...gone, ...[...fills].filter(([key]) => drawn.has(key))])
}

export function* groupByTile(layer: string, features: any[]): Generator<void, Map<string, any[]>> {
  const tiles = new Map<string, any[]>()
  let read = 0
  for (const f of features) {
    if (++read % 64 === 0) yield
    const tile = `${layer}/${f._z}/${f._x}/${f._y}`
    const pieces = tiles.get(tile)
    if (pieces) pieces.push(f)
    else tiles.set(tile, [f])
  }
  return tiles
}

export const reachesTile = ({ p, reach, k }: Reach, b: Bounds) =>
  p.lng + reach / k >= b.minLng && p.lng - reach / k <= b.maxLng &&
  p.lat + reach / 110574 >= b.minLat && p.lat - reach / 110574 <= b.maxLat

/** The placements, by key, a building piece lies wholly on. */
export function landmarksUnder(feature: any, reaches: Reach[]): string[] {
  const rings = polygonRings(feature.geometry)
  const first = rings[0]?.[0]
  if (!first) return []
  // The first vertex rules almost every building out without the full
  // test, which matters on a Manhattan tile with thousands of them.
  return reaches
    .filter(({ p, coverage, reach, k }) =>
      Math.abs(first[0] - p.lng) * k <= reach && Math.abs(first[1] - p.lat) * 110574 <= reach &&
      insideFootprint(p, coverage, rings))
    .map(r => r.id)
}
