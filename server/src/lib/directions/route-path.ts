/** A planned trip reduced to the path a saved route keeps: geometry, per-leg segments with their edges and cues, elevation and totals. */

import type { RouteCue, RouteEdge, RouteSegment } from '../../schema/routes.schema'
import type { RouteEdgeSegment, RouteInstruction } from '../../types/unified-routing.types'

export type RoutePathSegment = RouteSegment

export interface RoutePathStats {
  distance: number
  duration: number
  elevationGain?: number
  elevationLoss?: number
}

export interface RoutePath {
  geometry: Array<[number, number]>
  /** Per-vertex elevation aligned to `geometry`, when the engine returned it. */
  elevation?: number[]
  segments: RoutePathSegment[]
  stats: RoutePathStats
}

interface PathPoint {
  lat: number
  lng: number
  elevation?: number
}

interface PathSegment {
  mode: string
  geometry?: PathPoint[] | null
  distance?: number
  duration?: number
  totalElevationGain?: number
  totalElevationLoss?: number
  edgeSegments?: RouteEdgeSegment[]
  instructions?: RouteInstruction[]
  details?: { multimodalSegments?: PathSegment[] } | null
}

interface PathTrip {
  segments?: PathSegment[]
  tripStats?: { totalDistance?: number; totalDuration?: number }
}

interface CollectedLeg extends RoutePathSegment {
  elevation: Array<number | undefined>
}

/** The leaf legs that carry geometry; multimodal segments nest theirs under `details`. */
export function collectLegs(segments: PathSegment[] | undefined): CollectedLeg[] {
  return (segments ?? []).flatMap((segment): CollectedLeg[] => {
    if (segment.details?.multimodalSegments) return collectLegs(segment.details.multimodalSegments)
    const points = segment.geometry ?? []
    return [{
      mode: segment.mode,
      geometry: points.map(c => [c.lng, c.lat]),
      distance: segment.distance ?? 0,
      duration: segment.duration ?? 0,
      elevation: points.map(c => (typeof c.elevation === 'number' ? c.elevation : undefined)),
      ...(segment.edgeSegments?.length && { edges: compactEdges(segment.edgeSegments) }),
      ...(segment.instructions?.length && { cues: cuesOf(segment.instructions) }),
    }]
  })
}

const round = (value: number, places: number) => Math.round(value * 10 ** places) / 10 ** places
const EDGE_FIELDS = ['surface', 'roadClass', 'averageSlope', 'maxSlope', 'bikeSuitability', 'bikePriority', 'bikeFacility', 'getOffBike'] as const

function edgeOf(segment: RouteEdgeSegment): RouteEdge {
  const edge: RouteEdge = { startDistance: round(segment.startDistance, 1), endDistance: round(segment.endDistance, 1) }
  for (const field of EDGE_FIELDS) {
    const value = segment[field]
    if (value === undefined || value === null) continue
    ;(edge as Record<string, unknown>)[field] = typeof value === 'number' ? round(value, 1) : value
  }
  return edge
}

const sameAttributes = (a: RouteEdge, b: RouteEdge) => EDGE_FIELDS.every(field => a[field] === b[field])

/** The edge attributes a route keeps, with neighbours that read the same merged into one stretch. */
export function compactEdges(segments: RouteEdgeSegment[]): RouteEdge[] {
  const edges: RouteEdge[] = []
  for (const segment of segments) {
    const edge = edgeOf(segment)
    const last = edges.at(-1)
    if (last && sameAttributes(last, edge) && last.endDistance >= edge.startDistance) last.endDistance = edge.endDistance
    else edges.push(edge)
  }
  return edges
}

/** Each instruction placed at its distance from the leg's start; `distance` on an instruction runs to the next one. */
export function cuesOf(instructions: RouteInstruction[]): RouteCue[] {
  let travelled = 0
  return instructions.map((instruction) => {
    const cue: RouteCue = {
      type: instruction.type,
      text: instruction.text,
      coordinate: [instruction.coordinate.lng, instruction.coordinate.lat],
      startDistance: round(travelled, 1),
      ...(instruction.modifier && { modifier: instruction.modifier }),
      ...(instruction.exitNumber !== undefined && { exitNumber: instruction.exitNumber }),
      ...(instruction.streetName && { streetName: instruction.streetName }),
    }
    travelled += instruction.distance ?? 0
    return cue
  })
}

export function pathFromTrip(trip: PathTrip): RoutePath {
  const legs = collectLegs(trip.segments)
  const elevation = legs.flatMap(leg => leg.elevation)
  const sum = (field: 'totalElevationGain' | 'totalElevationLoss') =>
    (trip.segments ?? []).reduce((total, segment) => total + (segment[field] ?? 0), 0)
  const elevationGain = sum('totalElevationGain')
  const elevationLoss = sum('totalElevationLoss')
  return {
    geometry: legs.flatMap(leg => leg.geometry),
    elevation: elevation.some(value => value !== undefined) ? elevation.map(value => value ?? 0) : undefined,
    segments: legs.map(({ elevation: _elevation, ...leg }) => leg),
    stats: {
      distance: trip.tripStats?.totalDistance ?? 0,
      duration: trip.tripStats?.totalDuration ?? 0,
      elevationGain: elevationGain || undefined,
      elevationLoss: elevationLoss || undefined,
    },
  }
}
