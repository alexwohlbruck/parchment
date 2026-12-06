import * as turf from '@turf/turf'
import type { RouteCue, RouteEdge, RouteSegment } from '@/types/routes.types'

export type LngLatPair = [number, number]

/** Metres travelled to each vertex of a line. */
export function cumulativeDistances(geometry: readonly LngLatPair[]): number[] {
  const out: number[] = []
  let travelled = 0
  geometry.forEach((point, i) => {
    if (i > 0) travelled += turf.distance(geometry[i - 1], point, { units: 'meters' })
    out.push(travelled)
  })
  return out
}

/** Index of the last vertex at or before `distance`. */
function vertexBefore(distances: readonly number[], distance: number): number {
  let lo = 0
  let hi = distances.length - 1
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1
    if (distances[mid] <= distance) lo = mid
    else hi = mid - 1
  }
  return lo
}

/** The point `distance` metres along a line, interpolated between its vertices. */
export function pointAlong(geometry: readonly LngLatPair[], distances: readonly number[], distance: number): LngLatPair | null {
  if (geometry.length === 0) return null
  const i = vertexBefore(distances, distance)
  const a = geometry[i]
  const b = geometry[i + 1]
  if (!b) return a
  const span = distances[i + 1] - distances[i]
  const t = span > 0 ? Math.min(1, Math.max(0, (distance - distances[i]) / span)) : 0
  return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]
}

/** The part of a line between two distances along it. */
export function sliceAlong(geometry: readonly LngLatPair[], distances: readonly number[], from: number, to: number): LngLatPair[] {
  const start = pointAlong(geometry, distances, from)
  const end = pointAlong(geometry, distances, to)
  if (!start || !end) return []
  const inner = geometry.filter((_, i) => distances[i] > from && distances[i] < to)
  return [start, ...inner, end]
}

interface LegSpan {
  /** Metres along the whole line where the leg starts. */
  offset: number
  /** Measured length over the leg's engine-reported distance, so leg distances land on the drawn line. */
  scale: number
}

/** Where each leg sits on the joined line its geometries make. */
function legSpans(segments: readonly RouteSegment[], distances: readonly number[]): LegSpan[] {
  let vertex = 0
  return segments.map((segment) => {
    const first = Math.min(vertex, distances.length - 1)
    const last = Math.min(vertex + segment.geometry.length - 1, distances.length - 1)
    vertex += segment.geometry.length
    const measured = (distances[last] ?? 0) - (distances[first] ?? 0)
    return { offset: distances[first] ?? 0, scale: segment.distance > 0 && measured > 0 ? measured / segment.distance : 1 }
  })
}

/** Every leg's edges, placed by distance along the whole line. */
export function routeEdges(segments: readonly RouteSegment[], distances: readonly number[]): RouteEdge[] {
  const spans = legSpans(segments, distances)
  return segments.flatMap((segment, i) => (segment.edges ?? []).map(edge => ({
    ...edge,
    startDistance: spans[i].offset + edge.startDistance * spans[i].scale,
    endDistance: spans[i].offset + edge.endDistance * spans[i].scale,
  })))
}

/** The whole route's turns, placed along the line, without the arrive/depart cues where one leg hands over to the next. */
export function routeCues(segments: readonly RouteSegment[], distances: readonly number[]): RouteCue[] {
  const spans = legSpans(segments, distances)
  const last = segments.length - 1
  return segments.flatMap((segment, i) => (segment.cues ?? [])
    .filter(cue => !(cue.type === 'destination' && i < last) && !(cue.type === 'start' && i > 0))
    .map(cue => ({ ...cue, startDistance: spans[i].offset + cue.startDistance * spans[i].scale })))
}
