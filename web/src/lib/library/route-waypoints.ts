/**
 * Edits to a route's waypoint list. Each waypoint carries the path mode of the
 * leg arriving at it, so every edit has to keep legs attached to the right
 * points: a reversed leg arrives at what used to be its start.
 */

import type { RoutePathMode, RouteWaypoint } from '@/types/routes.types'

type Waypoints = readonly RouteWaypoint[]

const samePoint = (a: RouteWaypoint, b: RouteWaypoint) =>
  a.lat === b.lat && a.lng === b.lng

export function isClosedLoop(waypoints: Waypoints): boolean {
  return waypoints.length >= 3 && samePoint(waypoints[0], waypoints[waypoints.length - 1])
}

/** A copy of `waypoint` whose arriving leg is drawn as `pathMode`; snap is the default and is left implicit. */
export function withPathMode(
  waypoint: RouteWaypoint,
  pathMode: RoutePathMode | undefined,
): RouteWaypoint {
  const { pathMode: _previous, ...rest } = waypoint
  return pathMode === 'straight' ? { ...rest, pathMode } : rest
}

const startOf = (waypoint: RouteWaypoint) => withPathMode(waypoint, undefined)

/** Insert `point` at `index`; both halves of the split leg keep that leg's mode. */
export function insertWaypoint(
  waypoints: Waypoints,
  index: number,
  point: RouteWaypoint,
): RouteWaypoint[] {
  const at = Math.max(0, Math.min(index, waypoints.length))
  const inherited = at > 0 && at < waypoints.length ? waypoints[at].pathMode : undefined
  const out = [...waypoints]
  out.splice(at, 0, withPathMode(point, inherited))
  if (at === 0 && out[1]) out[1] = withPathMode(out[1], 'snap')
  return out
}

/**
 * Remove the waypoint at `index`. The merged leg keeps the mode of the leg
 * that arrived at the next point. Removing either end of a loop moves its
 * start to the next point and keeps it closed.
 */
export function removeWaypoint(waypoints: Waypoints, index: number): RouteWaypoint[] {
  const last = waypoints.length - 1
  if (index < 0 || index > last) return [...waypoints]

  if (isClosedLoop(waypoints) && (index === 0 || index === last)) {
    const core = waypoints.slice(1, -1)
    if (core.length < 2) return core.map(startOf)
    return [startOf(core[0]), ...core.slice(1), withPathMode(core[0], waypoints[last].pathMode)]
  }

  const out = waypoints.filter((_, i) => i !== index)
  if (index === 0 && out[0]) out[0] = startOf(out[0])
  return out
}

export function reverseWaypoints(waypoints: Waypoints): RouteWaypoint[] {
  const n = waypoints.length
  return waypoints.map((_, j) =>
    j === 0 ? startOf(waypoints[n - 1]) : withPathMode(waypoints[n - 1 - j], waypoints[n - j].pathMode),
  )
}

/** Append the way back to the start, each return leg drawn like its outbound twin. */
export function outAndBack(waypoints: Waypoints): RouteWaypoint[] {
  const back: RouteWaypoint[] = []
  for (let k = waypoints.length - 2; k >= 0; k--) {
    back.push(withPathMode(waypoints[k], waypoints[k + 1].pathMode))
  }
  return [...waypoints, ...back]
}

/** Rotate a closed loop so it starts and ends at `index`. */
export function startLoopAt(waypoints: Waypoints, index: number): RouteWaypoint[] {
  const last = waypoints.length - 1
  if (!isClosedLoop(waypoints) || index <= 0 || index >= last) return [...waypoints]
  const core = waypoints.slice(0, last)
  const arriving = (k: number) => (k === 0 ? waypoints[last] : waypoints[k]).pathMode
  const rotated = core.map((_, k) => {
    const source = (index + k) % core.length
    return k === 0 ? startOf(core[source]) : withPathMode(core[source], arriving(source))
  })
  return [...rotated, withPathMode(core[index], arriving(index))]
}
