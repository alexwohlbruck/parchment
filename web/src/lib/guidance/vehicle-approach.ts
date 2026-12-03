// When the vehicle a rider is waiting for really reaches their stop, judged
// from where it is rather than from the time the feed predicts.

import { distanceMeters } from '@/lib/map/motion/movement-interpolation'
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
const FASTEST = 1.3
/** A run the feed still expects this far off hasn't left: its vehicle is finishing an earlier trip of its block. */
export const STILL_TO_COME_MS = 4 * 60_000
/** Only a prediction about to run out is checked against how far away the vehicle still is. */
const OVERRULE_WITHIN_MS = 5 * 60_000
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

/** Gone past the stop on this run, rather than on an earlier trip of its block. */
export function hasLeft(approach: Approach, feedMs: number | null, nowMs: number): boolean {
  return approach.passed && !(feedMs != null && feedMs - nowMs > STILL_TO_COME_MS)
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
export function liveDepartureMs(approach: Approach, feedMs: number | null, paceMps: number, nowMs: number, closingMps: number | null = null): number {
  if (hasLeft(approach, feedMs, nowMs)) return Math.min(approach.atMs, feedMs ?? approach.atMs)
  if (approach.passed && feedMs != null) return feedMs
  const closing = closingMps ?? 0
  if (feedMs != null && feedMs > nowMs + DWELL_MS) {
    if (closingMps == null || feedMs - nowMs > OVERRULE_WITHIN_MS) return feedMs
    return Math.max(feedMs, approach.atMs + (approach.meters / (Math.max(paceMps, closing) * FASTEST)) * 1000)
  }
  const eta = approach.atMs + (approach.meters / Math.max(paceMps / DETOUR, closing)) * 1000
  return Math.max(eta, nowMs + DWELL_MS)
}

/** How long a run's fixes are kept to measure how fast it is closing in. */
export const CLOSING_WINDOW_MS = 3 * 60_000
const MIN_CLOSING_SPAN_MS = 60_000

/** How fast the vehicle has been closing on the stop over its recent fixes, straight-line, or null without enough of them. */
export function closingSpeed(samples: { atMs: number; meters: number }[]): number | null {
  const first = samples[0], last = samples.at(-1)
  if (!first || !last || last.atMs - first.atMs < MIN_CLOSING_SPAN_MS) return null
  return Math.max(0, (first.meters - last.meters) / ((last.atMs - first.atMs) / 1000))
}

/** `run` with its departure at `departureMs`, its later calls held back by however much later that is. */
export function retimedRun(run: VehicleCandidate, departureMs: number): VehicleCandidate {
  const later = Math.max(0, departureMs - run.departureMs)
  return { ...run, departureMs, calls: run.calls.map(call => ({ ...call, timeMs: call.timeMs + later })) }
}
