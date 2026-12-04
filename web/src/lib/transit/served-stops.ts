import type { RouteDetailStop } from '@/types/transit.types'
import { METERS_PER_DEGREE } from '@/lib/geo/earth'

/** How far a stop may sit from the route's drawn shape and still count
 *  as on its track. Grand Army Plaza is metres from the 4's line under
 *  Eastern Pkwy; the New Lots branch is a kilometre off it. */
const OWN_TRACK_M = 300

/** Distance from each stop to the route's shape. No shape means no basis
 *  to judge, so the map is empty and every stop passes. */
export function stopShapeDistances(
  stops: RouteDetailStop[],
  coords: ReadonlyArray<readonly [number, number]> | null | undefined,
): Map<string, number> {
  const map = new Map<string, number>()
  if (!coords || coords.length < 2) return map
  for (const s of stops) {
    const kx = METERS_PER_DEGREE * Math.cos((s.lat * Math.PI) / 180)
    const ky = 110_540
    let best = Infinity
    for (let i = 1; i < coords.length; i++) {
      const [ax, ay] = coords[i - 1]
      const [bx, by] = coords[i]
      const dx = (bx - ax) * kx
      const dy = (by - ay) * ky
      const px = (s.lng - ax) * kx
      const py = (s.lat - ay) * ky
      const len = dx * dx + dy * dy
      const t = len ? Math.max(0, Math.min(1, (px * dx + py * dy) / len)) : 0
      const ddx = px - t * dx
      const ddy = py - t * dy
      const d = ddx * ddx + ddy * ddy
      if (d < best) best = d
    }
    map.set(s.stopId, Math.sqrt(best))
  }
  return map
}

const onOwnTrack = (shapeDistance: Map<string, number>, s: RouteDetailStop) => {
  const d = shapeDistance.get(s.stopId)
  return d === undefined || d <= OWN_TRACK_M
}

interface ServedInput {
  /** Every stop on the line's full timetable, in route order. */
  stops: RouteDetailStop[]
  routeId: string | undefined
  /** Stops the agency's in-effect alerts add to or take off the path. */
  overrides: { serves: Set<string>; skips: Set<string> }
  /** Stops whose departure board has come back. */
  boardsRead: Set<string>
  /** The routes each read board names. */
  runningAt: Map<string, Set<string>>
  shapeDistance: Map<string, number>
}

/**
 * The stops on the path the train is actually taking.
 *
 * A line's full timetable is not what it is doing at three in the morning.
 * The R's list runs Forest Hills to Bay Ridge, but overnight the R is the
 * Whitehall–Bay Ridge shuttle, and a timeline that draws the other thirty
 * stations is describing a train that isn't there.
 *
 * Two sources answer it, each trusted for what it actually says:
 *
 * The departure boards are the spine. A stop is on the path unless its
 * board came back and did not name this line. Unknown keeps it: an unread
 * board is missing evidence, not a closed station.
 *
 * The agency's alerts refine the middle of that spine. A planned reroute
 * often never reaches the boards — when the 4 ran local for a parade,
 * Grand Army Plaza's board went on answering "2, 3" — and the alert names
 * each (route, stop) pair it adds or skips. But an informed entity is
 * only "this alert concerns this stop", and the MTA attaches them
 * generously: the parade alert named the whole New Lots branch while its
 * own text said "between Atlantic Av and Crown Hts–Utica Av". So a named
 * stop is only ADDED when it lies ON the route's own track (an
 * express-to-local reroute serves stops along the line it already runs;
 * an extension leaves it) and between stops the boards confirm — filling
 * in a run's middle, never extending a terminus. A named skip applies
 * anywhere: removing on the agency's word risks a missing dot, not a
 * phantom train. Alerts name stations while this list carries platforms,
 * so a stop matches by its own id or its parent's.
 *
 * If no stop is known to be served at all, the whole line is drawn,
 * because a path of nothing describes nothing.
 */
export function servedRouteStops({
  stops,
  routeId,
  overrides,
  boardsRead,
  runningAt,
  shapeDistance,
}: ServedInput): RouteDetailStop[] {
  if (!routeId) return stops
  const { serves, skips } = overrides
  const named = (set: Set<string>, s: RouteDetailStop) =>
    set.has(s.stopId) || (s.parentStation != null && set.has(s.parentStation))
  if (!boardsRead.size && !serves.size && !skips.size) return stops

  const boardServes = (s: RouteDetailStop) =>
    boardsRead.has(s.stopId) &&
    (runningAt.get(s.stopId)?.has(routeId) ?? false)
  let first = stops.findIndex(boardServes)
  let last = -1
  for (let i = stops.length - 1; i >= 0; i--) {
    if (boardServes(stops[i])) { last = i; break }
  }
  // No board has confirmed the line anywhere yet — no span to bound
  // additions by, so alerts may fill in anywhere for now.
  if (first < 0) { first = 0; last = stops.length - 1 }

  const onPath = stops.filter((s, i) => {
    if (named(skips, s)) return false
    if (named(serves, s) && i >= first && i <= last && onOwnTrack(shapeDistance, s)) return true
    return (
      !boardsRead.has(s.stopId) ||
      (runningAt.get(s.stopId)?.has(routeId) ?? true)
    )
  })
  return onPath.length ? onPath : stops
}

/**
 * Whether the running path leaves some of the line's track uncovered —
 * an end cut short, or a branch not being run — as opposed to mere
 * middle skips, which a train passes over the same rails.
 *
 * The map switches renderers on this. Portolan's ribbon can only draw
 * the timetable's line, and this is precisely the timetable being wrong:
 * on parade day the Sunday schedule ran the 4 to New Lots while every
 * train turned at Utica, so the ribbon overshot the line's real end by
 * a branch.
 */
export function pathLeavesOwnTrack(
  all: RouteDetailStop[],
  served: RouteDetailStop[],
  shapeDistance: Map<string, number>,
): boolean {
  if (!all.length || served.length === all.length) return false
  const ids = new Set(served.map((s) => s.stopId))
  let lo = Infinity
  let hi = -Infinity
  for (const s of served) {
    if (s.distanceAlongRoute < lo) lo = s.distanceAlongRoute
    if (s.distanceAlongRoute > hi) hi = s.distanceAlongRoute
  }
  return all.some(
    (s) =>
      !ids.has(s.stopId) &&
      (!onOwnTrack(shapeDistance, s) || s.distanceAlongRoute < lo || s.distanceAlongRoute > hi),
  )
}
