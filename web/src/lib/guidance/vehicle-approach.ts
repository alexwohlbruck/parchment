// When the vehicle a rider is waiting for really reaches their stop, judged
// from where it is rather than from the time the feed predicts.

import { distanceMeters } from '@/lib/map/movement-interpolation'
import type { LngLat } from '@/types/map.types'
import { distanceAlong, pointAt, type MeasuredLine } from './nav-route'
import type { VehicleCandidate } from './vehicle-switch'

/** A fix older than this says nothing about where the vehicle is now. */
export const STALE_POSITION_MS = 2 * 60_000
/** On the ride's own path this far beyond the boarding stop, the vehicle has left it. */
const PASSED_METERS = 80
const ON_PATH_METERS = 35
/** Further than this from the stop, a vehicle on the ride's path is more likely upstream on a loop than gone. */
const PASSED_WITHIN_METERS = 600
/** Road distance over straight-line distance, for a vehicle still on its way. */
const DETOUR = 1.3
/** How much faster than its timetable a vehicle may run between stops. */
const FASTEST = 1.6
/** A vehicle at the stop still lets riders on. */
const DWELL_MS = 20_000
const MIN_PACE = 3
const MAX_PACE = 20

export interface Approach {
  /** Straight-line distance from the vehicle to the boarding stop. */
  meters: number
  passed: boolean
  atMs: number
}

export interface BoardingPath {
  route: MeasuredLine
  /** Where the ride boards and alights, along the route. */
  boardS: number
  alightS: number
  stop: LngLat
}

/** Where the vehicle seen at `position` stands relative to the boarding stop, or null when the fix is too old to say. */
export function approachOf(path: BoardingPath, position: LngLat & { atMs: number }, nowMs: number): Approach | null {
  if (nowMs - position.atMs > STALE_POSITION_MS) return null
  const meters = distanceMeters(position, path.stop)
  const s = distanceAlong(path.route, position, path.boardS)
  const onPath = distanceMeters(pointAt(path.route, s), position) < ON_PATH_METERS
  const passed = onPath && s > path.boardS + PASSED_METERS && s <= path.alightS && meters < PASSED_WITHIN_METERS
  return { meters, passed, atMs: position.atMs }
}

/** The ride's timetabled speed, stops and dwell included, in m/s. */
export function ridePace(path: BoardingPath, startMs: number, endMs: number): number {
  const sec = (endMs - startMs) / 1000
  const pace = sec > 0 ? (path.alightS - path.boardS) / sec : MAX_PACE
  return Math.min(MAX_PACE, Math.max(MIN_PACE, pace))
}

/**
 * When the vehicle leaves the stop. The feed's prediction stands while it is
 * still to come and the vehicle could make it; a stale one that has run out
 * while the vehicle is still on its way gives way to the vehicle's own distance.
 */
export function liveDepartureMs(approach: Approach, feedMs: number | null, paceMps: number, nowMs: number): number {
  if (approach.passed) return Math.min(approach.atMs, feedMs ?? approach.atMs)
  const soonest = approach.atMs + (approach.meters / (paceMps * FASTEST)) * 1000
  if (feedMs != null && feedMs > nowMs + DWELL_MS) return Math.max(feedMs, soonest)
  const eta = approach.atMs + ((approach.meters * DETOUR) / paceMps) * 1000
  return Math.max(eta, nowMs + DWELL_MS)
}

/** `run` with its departure at `departureMs`, its later calls held back by however much later that is. */
export function retimedRun(run: VehicleCandidate, departureMs: number): VehicleCandidate {
  const later = Math.max(0, departureMs - run.departureMs)
  return { ...run, departureMs, calls: run.calls.map(call => ({ ...call, timeMs: call.timeMs + later })) }
}
