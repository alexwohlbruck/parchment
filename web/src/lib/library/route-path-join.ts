/**
 * A route whose legs mix road-following and straight lines: which stretches
 * go to the router, how a straight stretch is measured, and how the pieces
 * join back into one path.
 */

import type { RoutePath } from '@server/lib/directions/route-path'
import { haversineMeters } from '@/lib/geo/geo-line'
import type { RouteMode, RoutePathMode, RouteWaypoint } from '@/types/routes.types'

export interface PathRun {
  pathMode: RoutePathMode
  /** Waypoint indices, inclusive; the run covers legs `from`→`to`. */
  from: number
  to: number
}

/** Metres per second for timing a straight leg, which no router has measured. */
const STRAIGHT_SPEED: Record<RouteMode, number> = {
  walking: 1.4,
  cycling: 5,
  driving: 11,
}

const legMode = (waypoint: RouteWaypoint): RoutePathMode => waypoint.pathMode ?? 'snap'

/** Consecutive legs with the same path mode, in order. */
export function pathRuns(waypoints: readonly RouteWaypoint[]): PathRun[] {
  const runs: PathRun[] = []
  for (let k = 1; k < waypoints.length; k++) {
    const pathMode = legMode(waypoints[k])
    const last = runs.at(-1)
    if (last?.pathMode === pathMode) last.to = k
    else runs.push({ pathMode, from: k - 1, to: k })
  }
  return runs
}

export function straightPath(waypoints: readonly RouteWaypoint[], mode: RouteMode): RoutePath {
  const segments = waypoints.slice(1).map((to, k) => {
    const from = waypoints[k]
    const distance = haversineMeters(from.lat, from.lng, to.lat, to.lng)
    return {
      mode,
      geometry: [[from.lng, from.lat], [to.lng, to.lat]] as Array<[number, number]>,
      distance,
      duration: distance / STRAIGHT_SPEED[mode],
    }
  })
  return {
    geometry: waypoints.map(w => [w.lng, w.lat]),
    segments,
    stats: {
      distance: segments.reduce((sum, s) => sum + s.distance, 0),
      duration: segments.reduce((sum, s) => sum + s.duration, 0),
    },
  }
}

/** Fill gaps by straight-line interpolation along the vertex index, holding the ends. */
function fillElevation(values: Array<number | undefined>): number[] | undefined {
  const known = values.flatMap((v, i) => (v === undefined ? [] : [i]))
  if (!known.length) return undefined
  return values.map((v, i) => {
    if (v !== undefined) return v
    const next = known.find(k => k > i)
    const prev = [...known].reverse().find(k => k < i)
    if (prev === undefined) return values[next!]!
    if (next === undefined) return values[prev]!
    const t = (i - prev) / (next - prev)
    return values[prev]! + (values[next]! - values[prev]!) * t
  })
}

function climb(elevation: number[]): { gain: number; loss: number } {
  let gain = 0
  let loss = 0
  for (let i = 1; i < elevation.length; i++) {
    const delta = elevation[i] - elevation[i - 1]
    if (delta > 0) gain += delta
    else loss -= delta
  }
  return { gain, loss }
}

/** Join consecutive paths into one; the vertex they share is kept once. */
export function joinPaths(paths: RoutePath[]): RoutePath {
  if (paths.length === 1) return paths[0]
  const geometry: Array<[number, number]> = []
  const elevation: Array<number | undefined> = []
  let routedClimb = { gain: 0, loss: 0 }
  paths.forEach((path, p) => {
    const skip = p > 0 && geometry.length ? 1 : 0
    if (skip && elevation.at(-1) === undefined) elevation[elevation.length - 1] = path.elevation?.[0]
    geometry.push(...path.geometry.slice(skip))
    elevation.push(...path.geometry.slice(skip).map((_, i) => path.elevation?.[i + skip]))
    routedClimb = {
      gain: routedClimb.gain + (path.stats.elevationGain ?? 0),
      loss: routedClimb.loss + (path.stats.elevationLoss ?? 0),
    }
  })
  const filled = fillElevation(elevation)
  const straightClimb = paths.some(p => !p.elevation) && filled ? climb(filled) : null
  const gain = straightClimb?.gain ?? routedClimb.gain
  const loss = straightClimb?.loss ?? routedClimb.loss
  return {
    geometry,
    elevation: filled,
    segments: paths.flatMap(p => p.segments),
    stats: {
      distance: paths.reduce((sum, p) => sum + p.stats.distance, 0),
      duration: paths.reduce((sum, p) => sum + p.stats.duration, 0),
      elevationGain: gain || undefined,
      elevationLoss: loss || undefined,
    },
  }
}
