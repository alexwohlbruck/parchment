// Hazards a street segment passes through, read off the edge attributes the
// router already returns plus the route's own shape. Pure, so the same rules
// run for planning, rerouting and tests.

import type {
  Coordinate,
  RouteHazard,
} from '../../../types/unified-routing.types'
import { bikeLaneChanges } from './bike-lane'
import { sharpCurves } from './curve'
import { edgeHazards } from './edge'
import { steepGrades } from './grade'
import { HazardSegment, measure } from './hazard-path'

/** A crossing node sits between two edges, so one crossing can arrive twice. */
const SAME_POINT_METERS = 25

/** OSM signals each crosswalk of a junction, so one junction reads as a light on either side of it. */
const SIGNAL_JUNCTION_METERS = 45

/** Edges come in short runs; one stretch, or one crossing, of the same hazard reads as one. */
function mergeAdjacent(hazards: RouteHazard[], at: (d: number) => Coordinate): RouteHazard[] {
  const merged: RouteHazard[] = []
  const firstAt = new Map<RouteHazard, number>()
  for (const hazard of hazards) {
    const last = merged.findLast((h) => h.kind === hazard.kind)
    if (last && last.endDistance != null && hazard.endDistance != null && hazard.startDistance - last.endDistance < 1) {
      last.endDistance = Math.max(last.endDistance, hazard.endDistance)
      continue
    }
    if (last && last.endDistance == null && hazard.endDistance == null) {
      const first = firstAt.get(last) ?? last.startDistance
      if (hazard.kind === 'traffic_signals' && hazard.startDistance - first < SIGNAL_JUNCTION_METERS) {
        firstAt.set(last, first)
        last.startDistance = (first + hazard.startDistance) / 2
        last.coordinate = at(last.startDistance)
        continue
      }
      if (hazard.startDistance - first < SAME_POINT_METERS) continue
    }
    merged.push(hazard)
  }
  return merged
}

export interface RouteHazardsOptions {
  /** Hazards read from OSM tags along the route; when present, its real signals replace the crossing-based ones a driver or rider would otherwise get. */
  points?: RouteHazard[] | null
  /** Cold enough for bridge decks to ice over. */
  freezing?: boolean
}

const byStart = (a: RouteHazard, b: RouteHazard) => a.startDistance - b.startDistance

export function routeHazards(input: HazardSegment, options: RouteHazardsOptions = {}): RouteHazard[] {
  const geometry = input.geometry ?? []
  if (geometry.length < 2 || input.mode === 'transit') return []
  // Trip planning names the bike mode `biking`; everything here says `cycling`.
  const segment = { ...input, mode: input.mode === 'biking' ? 'cycling' : input.mode }
  const path = measure(geometry)
  const edges = edgeHazards(segment, path.at, options.freezing ?? false)
  const points = options.points
  const own = points && segment.mode !== 'walking' ? edges.filter((h) => h.kind !== 'traffic_signals') : edges
  const merged = mergeAdjacent([...own, ...(points ?? [])].sort(byStart), path.at)
  return [...merged, ...steepGrades(segment, path), ...sharpCurves(segment, path), ...bikeLaneChanges(segment, path)].sort(byStart)
}
