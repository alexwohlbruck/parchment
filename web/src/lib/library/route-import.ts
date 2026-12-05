/** Turning a track from a GPX or KML file into the waypoints of a new route. */

import { simplify } from '@turf/turf'
import type { FeatureCollection, Position } from 'geojson'
import type { RouteWaypoint } from '@/types/routes.types'

/** Roads are found again between these, so a few points carry the shape. */
export const MAX_ROAD_POINTS = 25
/** Every point is a handle on the map; past this the line is unworkable to edit. */
export const MAX_TRACK_POINTS = 120

export interface ImportedTrack {
  name: string
  /** `[lng, lat]` or `[lng, lat, ele]`, in travel order. */
  positions: Position[]
}

function lines(collection: FeatureCollection): Position[][] {
  return collection.features.flatMap(({ geometry }) => {
    if (geometry?.type === 'LineString') return [geometry.coordinates]
    if (geometry?.type === 'MultiLineString') return geometry.coordinates
    return []
  })
}

/** The file's first line, its parts joined; null when it holds only points. */
export function trackFromCollection(collection: FeatureCollection, fallbackName: string): ImportedTrack | null {
  const first = collection.features.find(
    f => f.geometry?.type === 'LineString' || f.geometry?.type === 'MultiLineString',
  )
  if (!first) return null
  const positions = lines({ type: 'FeatureCollection', features: [first] })
    .flat()
    .filter((p, i, all) => i === 0 || p[0] !== all[i - 1][0] || p[1] !== all[i - 1][1])
  if (positions.length < 2) return null
  const name = first.properties?.name
  return { name: typeof name === 'string' && name.trim() ? name.trim() : fallbackName, positions }
}

/**
 * At most `maxPoints` of the track's own points, keeping its first and last
 * and the ones that hold its shape. The tolerance is searched, so a short
 * track keeps its detail and a long one still fits.
 */
export function simplifyTrack(positions: Position[], maxPoints: number): Position[] {
  if (positions.length <= maxPoints) return positions
  const line = { type: 'LineString' as const, coordinates: positions.map(([lng, lat]) => [lng, lat]) }
  const reduce = (tolerance: number) =>
    simplify(line, { tolerance, highQuality: true, mutate: false }).coordinates
  let low = 0
  let high = 0.01
  while (reduce(high).length > maxPoints && high < 10) high *= 2
  let best = reduce(high)
  for (let i = 0; i < 30; i++) {
    const mid = (low + high) / 2
    const kept = reduce(mid)
    if (kept.length > maxPoints) low = mid
    else {
      high = mid
      best = kept
    }
  }
  return best
}

/** Waypoints for a track, either re-routed along roads or drawn as the track itself. */
export function trackWaypoints(track: ImportedTrack, followRoads: boolean): RouteWaypoint[] {
  const kept = simplifyTrack(track.positions, followRoads ? MAX_ROAD_POINTS : MAX_TRACK_POINTS)
  return kept.map(([lng, lat], i) =>
    followRoads || i === 0 ? { lat, lng } : { lat, lng, pathMode: 'straight' as const },
  )
}
