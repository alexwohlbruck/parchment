/** Which leg of a routed path a point on the map belongs to, for inserting a via-point there. */

import { METERS_PER_DEGREE } from '@/lib/geo/earth'
import type { RouteWaypoint } from '@/types/routes.types'

type Coord = [number, number]

/** A waypoint that already sits on the line still counts as reached when it snapped this far away. */
const ANCHOR_SLACK_M = 15

function flatMeters(origin: Coord) {
  const kx = METERS_PER_DEGREE * Math.cos((origin[1] * Math.PI) / 180)
  return ([lng, lat]: Coord): [number, number] => [
    (lng - origin[0]) * kx,
    (lat - origin[1]) * METERS_PER_DEGREE,
  ]
}

function closestOnSegment(a: Coord, b: Coord, p: Coord): { point: Coord; meters: number } {
  const project = flatMeters(a)
  const [bx, by] = project(b)
  const [px, py] = project(p)
  const len2 = bx * bx + by * by
  const t = len2 ? Math.max(0, Math.min(1, (px * bx + py * by) / len2)) : 0
  return {
    point: [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t],
    meters: Math.hypot(px - t * bx, py - t * by),
  }
}

function vertexMeters(a: Coord, b: Coord): number {
  const [x, y] = flatMeters(a)(b)
  return Math.hypot(x, y)
}

/**
 * Cut a routed path into one piece per leg between consecutive waypoints.
 * Each waypoint is matched to the earliest vertex at least as close as any
 * later one, searching on from the previous match, so a route that retraces
 * itself still splits in travel order.
 */
export function splitLegs(geometry: Coord[], waypoints: readonly RouteWaypoint[]): Coord[][] {
  if (waypoints.length < 2 || geometry.length < 2) return []
  const anchors = [0]
  for (let k = 1; k < waypoints.length; k++) {
    const target: Coord = [waypoints[k].lng, waypoints[k].lat]
    const from = anchors[k - 1]
    if (k === waypoints.length - 1) {
      anchors.push(geometry.length - 1)
      continue
    }
    const distances = geometry.slice(from).map(v => vertexMeters(target, v))
    const best = Math.min(...distances)
    anchors.push(from + distances.findIndex(d => d <= best + ANCHOR_SLACK_M))
  }
  return anchors.slice(1).map((end, k) => geometry.slice(anchors[k], end + 1))
}

export interface LegHit {
  /** The leg runs from waypoint `leg` to `leg + 1`; a via-point goes in at `leg + 1`. */
  leg: number
  point: Coord
  meters: number
}

/** The point on any leg nearest `target`. */
export function nearestLeg(legs: Coord[][], target: Coord): LegHit | null {
  let hit: LegHit | null = null
  legs.forEach((line, leg) => {
    for (let i = 1; i < line.length; i++) {
      const { point, meters } = closestOnSegment(line[i - 1], line[i], target)
      if (!hit || meters < hit.meters) hit = { leg, point, meters }
    }
  })
  return hit
}
