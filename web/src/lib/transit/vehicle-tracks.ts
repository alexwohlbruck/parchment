import type { LngLat } from '@/types/map.types'
import {
  interpolateAlongPolyline,
  snapToPolyline,
  type PolylineDistances,
} from '@/lib/map/motion/constrained-track'
import { easeOut, MIN_DR_SPEED } from '@/lib/map/motion/movement-interpolation'
import {
  alongTrack,
  arrivalSpeed,
  correctionFor,
  fixConfidence,
  measuredSpeed,
  nextSpeed,
  pushFix,
  signedProgress,
  type VehicleFix,
} from '@/lib/transit/vehicle-motion'
import { lerpLatLng, projectLatLng } from '@/lib/geo/geodesy'
import { clamp } from '@/lib/math'

/** Duration of the easeOut blend when a new fix arrives (ms). */
const TRANSITION_MS = 2000

/** Speed halves every this many seconds during dead-reckoning. */
const DECAY_HALF_LIFE_SEC = 20
const DECAY_TAU = DECAY_HALF_LIFE_SEC / Math.LN2

/** Stop dead-reckoning after this long without an update. */
const MAX_COAST_SEC = 60

/** Max realistic speed (m/s) by GTFS route_type. Prevents GPS noise
 *  from making a streetcar appear to fly down the tracks at 50mph. */
const MAX_SPEED_BY_TYPE: Record<number, number> = {
  0: 14,   // tram/streetcar: ~50 km/h
  1: 36,   // subway: ~130 km/h
  2: 45,   // rail: ~160 km/h
  3: 25,   // bus: ~90 km/h
  4: 14,   // ferry: ~50 km/h
}
const DEFAULT_MAX_SPEED = 25 // m/s (~90 km/h)

/** Coasting off-shape runs straight past corners, so it never gets full trust. */
const FREE_MAX_CONFIDENCE = 0.5

// ── Transit track types ──────────────────────────────────────────

export interface ConstrainedTransitTrack {
  kind: 'constrained'
  polyline: LngLat[]
  cumulativeDistances: number[]
  totalLength: number

  /** Distance along polyline at the start of the current transition. */
  blendFromDist: number
  /** Distance along polyline where the latest GPS fix snapped to. */
  targetDist: number
  /** Wall-clock ms when the transition began. */
  transitionStartMs: number
  /** Blend duration (ms). 0 on first sample. */
  transitionDurationMs: number

  smoothedSpeed: number
  heading: number | null
  lastSampleTimestamp: number
  /** Monotonic distance clamp — never renders below this. Updated per frame. */
  highWaterDist: number

  /** Multiplier on dead-reckoning speed, from `fixConfidence`. */
  drConfidence: number
  fixes: VehicleFix[]
}

export interface FreeTransitTrack {
  kind: 'free'

  blendFrom: LngLat
  target: LngLat
  transitionStartMs: number
  transitionDurationMs: number

  smoothedSpeed: number
  heading: number | null
  lastSampleTimestamp: number

  drConfidence: number
  fixes: VehicleFix[]
}

export type TransitTrack = ConstrainedTransitTrack | FreeTransitTrack

// ── Helpers ──────────────────────────────────────────────────────

/** Integrated distance with exponential speed decay: d(t) = v₀·τ·(1 − e^(−t/τ)) */
function decayedDist(speed: number, sec: number): number {
  if (speed < MIN_DR_SPEED) return 0
  const capped = Math.min(sec, MAX_COAST_SEC)
  return speed * DECAY_TAU * (1 - Math.exp(-capped / DECAY_TAU))
}

export interface SampleRow {
  lat: number
  lng: number
  timestamp: number
  speed: number | null
  heading: number | null
  routeType: number | string | null
  nextStopId: string | null
  nextStopArrival: number | null
}

function maxSpeedFor(routeType: SampleRow['routeType']): number {
  const rt = typeof routeType === 'number' ? routeType : 3
  return MAX_SPEED_BY_TYPE[rt] ?? DEFAULT_MAX_SPEED
}

export function sampleFix(row: SampleRow): VehicleFix {
  return { lngLat: { lat: row.lat, lng: row.lng }, timestampMs: row.timestamp }
}

/** Glide over the gap between fixes, so the vehicle arrives as the next one does. */
function transitionMs(row: SampleRow, existing: TransitTrack): number {
  const dt = (row.timestamp - existing.lastSampleTimestamp) / 1000
  return dt > 2 ? dt * 1000 : TRANSITION_MS
}

/** A stop of the followed route, by the id a vehicle reports as its next. */
export interface ShapeStop {
  stopId: string
  lat: number
  lng: number
}

export interface ShapeCache {
  polyline: LngLat[]
  distances: PolylineDistances
}

// ── Track builders ─────────────────────────────────────────────

export function buildConstrainedTrack(
  existing: TransitTrack | undefined,
  row: SampleRow,
  shape: ShapeCache,
  now: number,
  stops: ShapeStop[],
): ConstrainedTransitTrack {
  const { polyline, distances } = shape
  const { cumulativeDistances, totalLength } = distances
  const distAlong = (p: LngLat) =>
    snapToPolyline(p, polyline, cumulativeDistances, totalLength).fraction * totalLength

  const fixes = pushFix(existing?.fixes ?? [], sampleFix(row))
  const pathFixes = fixes.map((f) => ({ dist: distAlong(f.lngLat), timestampMs: f.timestampMs }))
  const newTargetDist = pathFixes[pathFixes.length - 1].dist
  const heading = snapToPolyline(
    { lat: row.lat, lng: row.lng }, polyline, cumulativeDistances, totalLength,
  ).bearing
  const maxSpeed = maxSpeedFor(row.routeType)

  const base = {
    kind: 'constrained' as const,
    polyline,
    cumulativeDistances,
    totalLength,
    transitionStartMs: now,
    heading,
    lastSampleTimestamp: row.timestamp,
    fixes,
  }

  if (!existing) {
    return {
      ...base,
      blendFromDist: newTargetDist,
      targetDist: newTargetDist,
      transitionDurationMs: 0,
      smoothedSpeed: Math.min(row.speed ?? 0, maxSpeed),
      highWaterDist: newTargetDist,
      drConfidence: 0,
    }
  }

  const currentDist = existing.kind === 'constrained'
    ? predictConstrainedDist(existing, now)
    : distAlong(predictFree(existing, now))

  const nextStopDist = row.nextStopArrival
    ? stopDistOnShape(stops, row.nextStopId, polyline, cumulativeDistances, totalLength)
    : null
  const smoothedSpeed = nextSpeed({
    previous: existing.smoothedSpeed,
    arrival: nextStopDist != null && row.nextStopArrival
      ? arrivalSpeed(nextStopDist - newTargetDist, row.timestamp, row.nextStopArrival)
      : null,
    measured: measuredSpeed(pathFixes),
    feedReportsSpeed: (row.speed ?? 0) > 0,
    maxSpeed,
  })

  const correction = correctionFor(newTargetDist - currentDist)
  if (correction !== 'glide') {
    const settled = correction === 'hold' ? currentDist : newTargetDist
    return {
      ...base,
      blendFromDist: settled,
      targetDist: settled,
      transitionDurationMs: 0,
      smoothedSpeed,
      highWaterDist: settled,
      drConfidence: 0,
    }
  }

  return {
    ...base,
    blendFromDist: currentDist,
    targetDist: newTargetDist,
    transitionDurationMs: transitionMs(row, existing),
    smoothedSpeed,
    highWaterDist: existing.kind === 'constrained' ? existing.highWaterDist : currentDist,
    drConfidence: fixConfidence(pathFixes),
  }
}

export function buildFreeTrack(
  existing: TransitTrack | undefined,
  row: SampleRow,
  now: number,
): FreeTransitTrack {
  const samplePos: LngLat = { lat: row.lat, lng: row.lng }
  const fixes = pushFix(existing?.fixes ?? [], sampleFix(row))
  const maxSpeed = maxSpeedFor(row.routeType)

  const base = {
    kind: 'free' as const,
    transitionStartMs: now,
    heading: row.heading ?? existing?.heading ?? null,
    lastSampleTimestamp: row.timestamp,
    fixes,
  }

  if (!existing) {
    return {
      ...base,
      blendFrom: samplePos,
      target: samplePos,
      transitionDurationMs: 0,
      smoothedSpeed: Math.min(row.speed ?? 0, maxSpeed),
      drConfidence: 0,
    }
  }

  const currentPos = existing.kind === 'free'
    ? predictFree(existing, now)
    : predictConstrained(existing, now)

  const pathFixes = alongTrack(fixes)
  const smoothedSpeed = nextSpeed({
    previous: existing.smoothedSpeed,
    arrival: null,
    measured: measuredSpeed(pathFixes),
    feedReportsSpeed: (row.speed ?? 0) > 0,
    maxSpeed,
  })

  const progress = existing.heading != null
    ? signedProgress(currentPos, samplePos, existing.heading)
    : 0
  const correction = correctionFor(progress)
  if (correction !== 'glide') {
    const settled = correction === 'hold' ? currentPos : samplePos
    return {
      ...base,
      blendFrom: settled,
      target: settled,
      transitionDurationMs: 0,
      smoothedSpeed,
      drConfidence: 0,
    }
  }

  return {
    ...base,
    blendFrom: currentPos,
    target: samplePos,
    transitionDurationMs: transitionMs(row, existing),
    smoothedSpeed,
    drConfidence: Math.min(fixConfidence(pathFixes), FREE_MAX_CONFIDENCE),
  }
}

/** Find a stop's distance along the route shape by matching stop position
 *  to the nearest point on the polyline. Returns null if stop not found. */
export function stopDistOnShape(
  stops: ShapeStop[],
  stopId: string | null,
  polyline: LngLat[],
  cumulativeDistances: number[],
  totalLength: number,
): number | null {
  if (!stopId || !stops.length) return null
  // Try exact match and stripped-suffix match (e.g. "101N" → "101")
  const stop = stops.find(s => s.stopId === stopId)
    ?? stops.find(s => stopId.startsWith(s.stopId))
    ?? stops.find(s => s.stopId.startsWith(stopId))
  if (!stop) return null

  const snap = snapToPolyline(
    { lat: stop.lat, lng: stop.lng },
    polyline,
    cumulativeDistances,
    totalLength,
  )
  return snap.fraction * totalLength
}

// ── Prediction ─────────────────────────────────────────────────
//
// The core idea: blend from the current animated position toward a
// continuously-advancing dead-reckoned ideal. During the transition,
// the vehicle eases from where it was to where pure DR says it
// should be. After the transition, it's seamlessly on pure DR.
// This naturally accelerates when behind and decelerates when ahead.

export function predictTransit(track: TransitTrack, now: number): LngLat {
  if (track.kind === 'constrained') {
    return predictConstrained(track, now)
  }
  return predictFree(track, now)
}

export function predictConstrained(track: ConstrainedTransitTrack, now: number): LngLat {
  const dist = predictConstrainedDist(track, now)
  const fraction = track.totalLength > 0 ? dist / track.totalLength : 0
  return interpolateAlongPolyline(
    clamp(fraction, 0, 1),
    track.polyline,
    track.cumulativeDistances,
    track.totalLength,
  ).position
}

export function predictConstrainedDist(track: ConstrainedTransitTrack, now: number): number {
  const elapsed = now - track.transitionStartMs
  const elapsedSec = elapsed / 1000

  // Phase 1: glide from previous position toward the GPS target
  // over the sample interval (constant speed, no easing).
  if (track.transitionDurationMs > 0 && elapsed < track.transitionDurationMs) {
    const u = elapsed / track.transitionDurationMs
    const dist = track.blendFromDist + (track.targetDist - track.blendFromDist) * u
    track.highWaterDist = Math.max(dist, track.highWaterDist)
    return Math.min(track.highWaterDist, track.totalLength)
  }

  // Phase 2: coast forward from the fix at a decaying, confidence-scaled speed.
  const sinceArrival = elapsedSec - (track.transitionDurationMs / 1000)
  const effectiveSpeed = track.smoothedSpeed * track.drConfidence
  if (sinceArrival > 0 && effectiveSpeed >= MIN_DR_SPEED && sinceArrival < MAX_COAST_SEC) {
    const projected = track.targetDist + decayedDist(effectiveSpeed, sinceArrival)
    track.highWaterDist = Math.max(track.highWaterDist, projected)
  }

  return Math.min(track.highWaterDist, track.totalLength)
}

export function predictFree(track: FreeTransitTrack, now: number): LngLat {
  const elapsed = now - track.transitionStartMs
  const elapsedSec = elapsed / 1000

  // Where confidence-scaled dead-reckoning from the target says we should be
  let idealPos: LngLat
  const effectiveSpeed = track.smoothedSpeed * track.drConfidence
  if (effectiveSpeed >= MIN_DR_SPEED && track.heading != null) {
    const drDist = decayedDist(effectiveSpeed, elapsedSec)
    idealPos = projectLatLng(track.target, 1, track.heading, drDist)
  } else {
    idealPos = track.target
  }

  if (track.transitionDurationMs > 0 && elapsed < track.transitionDurationMs) {
    const u = easeOut(elapsed / track.transitionDurationMs)
    return lerpLatLng(track.blendFrom, idealPos, u)
  }

  return idealPos
}
