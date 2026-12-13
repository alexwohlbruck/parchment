// Decides whether a recorded trip was a transit ride, from its fixes and the rides the timetable offered.

import { flatMeters } from '../geo/flat-distance'
import { projectAlong } from '../geo/polyline-projection'
import { routeTypeForMotisMode } from '../transit/motis-mode'
import type { Coordinate } from '../../types/unified-routing.types'
import { TravelMode } from '../../types/unified-routing.types'
import type { TransitItinerary, TransitLeg } from '../../types/integration/transit-routing.types'
import type {
  LocationHistorySegment,
  LocationHistoryTransitLeg,
  LocationTracePoint,
} from '../../types/location-history.types'

const MINUTE = 60_000
const DAY = 24 * 60 * MINUTE
const WEEK = 7 * DAY

export const TRANSIT_THRESHOLDS = {
  minDistanceM: 800,
  minDurationS: 240,
  /** Above brisk walking, so a "walk" this fast is doubtful. */
  maxWalkingAvgMps: 3,
  boardEarlyMs: 2 * MINUTE,
  alightLateMs: 3 * MINUTE,
  alightEarlyMs: 15 * MINUTE,
  tightFitMs: 5 * MINUTE,
  pathRadiusM: 200,
  minOnPath: 0.7,
  strongOnPath: 0.9,
  gapMinM: 500,
  gapMedianFactor: 4,
  gapRouteRadiusM: 150,
  stationRadiusM: 250,
  walkMaxMps: 2.5,
  walkMinMs: MINUTE,
  dwellRadiusM: 50,
  dwellMinMs: 10_000,
  stillMps: 0.7,
  dwellMinStops: 3,
  dwellRatio: 0.5,
  minScore: 5,
  staleAfterMs: 2 * DAY,
} as const

const T = TRANSIT_THRESHOLDS

export interface TransitSignals {
  fit: number
  onPath: number
  gaps: number
  gapShare: number
  stations: boolean
  walkIn: boolean
  walkOut: boolean
  dwellRatio: number | null
}

export interface TransitMatch {
  score: number
  signals: TransitSignals
  legs: LocationHistoryTransitLeg[]
  geometry: Coordinate[]
}

/** Every nth fix, keeping the last, so a dense trace costs at most `max` fixes to score. */
export function thinTrace(trace: LocationTracePoint[], max = 600): LocationTracePoint[] {
  if (trace.length <= max) return trace
  const stride = Math.ceil(trace.length / max)
  return trace.filter((_, i) => i % stride === 0 || i === trace.length - 1)
}

/** Trips whose recorded mode can't be taken at its word. */
export function isTransitCandidate(segment: LocationHistorySegment): boolean {
  if (segment.distance < T.minDistanceM || segment.duration < T.minDurationS) return false
  if (segment.mode === TravelMode.DRIVING || segment.mode === TravelMode.TRANSIT) return true
  const unsure = segment.mode === TravelMode.WALKING || segment.mode === TravelMode.UNKNOWN
  return unsure && segment.distance / segment.duration > T.maxWalkingAvgMps
}

/**
 * Whole weeks to add to an old trip so the timetable is asked about a day it still holds,
 * landing on or after `now` and keeping the weekday and time.
 */
export function serviceWeekShift(tripStartMs: number, nowMs: number): number {
  if (nowMs - tripStartMs <= T.staleAfterMs) return 0
  return Math.ceil((nowMs - tripStartMs) / WEEK) * WEEK
}

/** The itinerary moved back by `shiftMs`, so its times line up with the trip. */
export function shiftItinerary(itinerary: TransitItinerary, shiftMs: number): TransitItinerary {
  if (shiftMs === 0) return itinerary
  const iso = (s: string | undefined) => (s ? new Date(Date.parse(s) - shiftMs).toISOString() : s)
  return {
    ...itinerary,
    startTime: iso(itinerary.startTime)!,
    endTime: iso(itinerary.endTime)!,
    legs: itinerary.legs.map((leg) => ({
      ...leg,
      startTime: iso(leg.startTime)!,
      endTime: iso(leg.endTime)!,
      from: { ...leg.from, arrival: iso(leg.from.arrival), departure: iso(leg.from.departure) },
      to: { ...leg.to, arrival: iso(leg.to.arrival), departure: iso(leg.to.departure) },
      intermediateStops: leg.intermediateStops?.map((s) => ({
        ...s,
        arrival: iso(s.arrival),
        departure: iso(s.departure),
      })),
    })),
  }
}

/**
 * The best-scoring ride that explains the trip, or null when the evidence is short of
 * conclusive. `alreadyTransit` is the tracker calling it transit, which needs no mode evidence.
 */
export function classifyTransitTrip(input: {
  startTime: number
  endTime: number
  trace: LocationTracePoint[]
  itineraries: TransitItinerary[]
  alreadyTransit?: boolean
}): TransitMatch | null {
  let best: TransitMatch | null = null
  for (const itinerary of input.itineraries) {
    const match = scoreItinerary(input, itinerary)
    if (match && (!best || match.score > best.score)) best = match
  }
  return best
}

function scoreItinerary(
  input: Parameters<typeof classifyTransitTrip>[0],
  itinerary: TransitItinerary,
): TransitMatch | null {
  const rides = itinerary.legs.filter((leg) => leg.transitLeg)
  if (rides.length === 0) return null
  const board = Date.parse(rides[0].startTime)
  const alight = Date.parse(rides[rides.length - 1].endTime)
  const { startTime, endTime, trace } = input

  if (board < startTime - T.boardEarlyMs) return null
  if (alight > endTime + T.alightLateMs || alight < endTime - T.alightEarlyMs) return null

  const boardStop = rides[0].from
  const alightStop = rides[rides.length - 1].to
  const timed = trace.length > 1 && trace.every((p) => p.time != null)
  const boardFix = nearestIndex(trace, boardStop)
  const alightFix = nearestIndex(trace, alightStop)

  let fit = 1
  if (timed && boardFix >= 0 && alightFix >= 0) {
    const boardErr = Math.abs(trace[boardFix].time! - board)
    const alightErr = Math.abs(trace[alightFix].time! - alight)
    if (boardErr <= T.tightFitMs && alightErr <= T.tightFitMs) fit = 2
  } else if (Math.abs(alight - endTime) <= 2 * T.tightFitMs) {
    fit = 2
  }

  const paths = itinerary.legs.map(legLine)
  const onPath = trace.length
    ? trace.filter((p) => paths.some((line) => projectAlong(line, p).offset <= T.pathRadiusM)).length / trace.length
    : 0
  if (onPath < T.minOnPath) return null

  const rideLines = rides.map(legLine)
  const rideLength = rideLines.reduce((sum, line) => sum + lineLength(line), 0)
  const { gaps, gapMeters } = undergroundGaps(trace, rideLines)
  const gapShare = rideLength > 0 ? gapMeters / rideLength : 0

  const stations =
    boardFix >= 0 &&
    alightFix >= 0 &&
    flatMeters(trace[boardFix], boardStop) <= T.stationRadiusM &&
    flatMeters(trace[alightFix], alightStop) <= T.stationRadiusM

  const walkIn = timed && boardFix > 0 && isWalk(trace.slice(0, boardFix + 1))
  const walkOut = timed && alightFix >= 0 && alightFix < trace.length - 1 && isWalk(trace.slice(alightFix))
  const dwellRatio = timed ? stopDwellRatio(trace, rides) : null

  const signals: TransitSignals = { fit, onPath, gaps, gapShare, stations, walkIn, walkOut, dwellRatio }
  const score =
    fit +
    (onPath >= T.strongOnPath ? 1 : 0) +
    (gaps > 0 ? (gapShare >= 1 / 3 ? 3 : 2) : 0) +
    (stations ? 1 : 0) +
    (walkIn ? 1 : 0) +
    (walkOut ? 1 : 0) +
    (dwellRatio != null && dwellRatio >= T.dwellRatio ? 2 : 0)

  const carCannot = gaps > 0 || (dwellRatio != null && dwellRatio >= T.dwellRatio && walkIn && walkOut)
  if (!input.alreadyTransit && (!carCannot || score < T.minScore)) return null

  return {
    score,
    signals,
    legs: rides.map(toHistoryLeg),
    geometry: snapGeometry(trace, boardFix, alightFix, itinerary),
  }
}

function legLine(leg: TransitLeg): Coordinate[] {
  const coords = leg.geometry?.coordinates
  if (coords && coords.length > 1) return coords.map(([lng, lat]) => ({ lat, lng }))
  return [
    { lat: leg.from.lat, lng: leg.from.lng },
    { lat: leg.to.lat, lng: leg.to.lng },
  ]
}

function lineLength(line: Coordinate[]): number {
  let sum = 0
  for (let i = 1; i < line.length; i++) sum += flatMeters(line[i - 1], line[i])
  return sum
}

function nearestIndex(trace: LocationTracePoint[], target: Coordinate): number {
  let best = -1
  let bestD = Infinity
  trace.forEach((p, i) => {
    const d = flatMeters(p, target)
    if (d < bestD) {
      bestD = d
      best = i
    }
  })
  return best
}

function median(values: number[]): number {
  if (values.length === 0) return 0
  const sorted = [...values].sort((a, b) => a - b)
  return sorted[Math.floor(sorted.length / 2)]
}

/** Jumps where the signal was lost along the ride, and the ground they cover. */
function undergroundGaps(trace: LocationTracePoint[], rideLines: Coordinate[][]) {
  const steps = trace.slice(1).map((p, i) => flatMeters(trace[i], p))
  const minGap = Math.max(T.gapMinM, median(steps) * T.gapMedianFactor)
  const onRide = (p: Coordinate) => rideLines.some((line) => projectAlong(line, p).offset <= T.gapRouteRadiusM)
  let gaps = 0
  let gapMeters = 0
  steps.forEach((step, i) => {
    if (step >= minGap && onRide(trace[i]) && onRide(trace[i + 1])) {
      gaps++
      gapMeters += step
    }
  })
  return { gaps, gapMeters }
}

function isWalk(points: LocationTracePoint[]): boolean {
  if (points.length < 2) return false
  const span = points[points.length - 1].time! - points[0].time!
  if (span < T.walkMinMs) return false
  const speeds: number[] = []
  for (let i = 1; i < points.length; i++) {
    const dt = (points[i].time! - points[i - 1].time!) / 1000
    if (dt > 0) speeds.push(flatMeters(points[i - 1], points[i]) / dt)
  }
  return speeds.length > 0 && median(speeds) <= T.walkMaxMps
}

/** Share of the stops passed above ground where the trace stood still. */
function stopDwellRatio(trace: LocationTracePoint[], rides: TransitLeg[]): number | null {
  const stops = rides.flatMap((leg) => leg.intermediateStops ?? [])
  let passed = 0
  let dwelt = 0
  for (const stop of stops) {
    let near = false
    let stillMs = 0
    for (let i = 1; i < trace.length; i++) {
      const a = trace[i - 1]
      const b = trace[i]
      if (flatMeters(b, stop) > T.dwellRadiusM) continue
      near = true
      const dt = b.time! - a.time!
      if (flatMeters(a, stop) <= T.dwellRadiusM && dt > 0 && (flatMeters(a, b) / dt) * 1000 <= T.stillMps) stillMs += dt
    }
    if (!near) continue
    passed++
    if (stillMs >= T.dwellMinMs) dwelt++
  }
  return passed >= T.dwellMinStops ? dwelt / passed : null
}

function toHistoryLeg(leg: TransitLeg): LocationHistoryTransitLeg {
  return {
    line: {
      name: leg.routeShortName || leg.routeLongName || leg.headsign || '',
      color: leg.routeColor ? leg.routeColor.replace('#', '') : null,
      textColor: leg.routeTextColor ? leg.routeTextColor.replace('#', '') : null,
      routeType: routeTypeForMotisMode(leg.mode),
    },
    from: { name: leg.from.name, coordinate: { lat: leg.from.lat, lng: leg.from.lng } },
    to: { name: leg.to.name, coordinate: { lat: leg.to.lat, lng: leg.to.lng } },
    startTime: leg.startTime,
    endTime: leg.endTime,
    geometry: legLine(leg),
  }
}

/** The walk in as recorded, the ride along its route shapes, then the walk out as recorded. */
function snapGeometry(
  trace: LocationTracePoint[],
  boardFix: number,
  alightFix: number,
  itinerary: TransitItinerary,
): Coordinate[] {
  const firstRide = itinerary.legs.findIndex((leg) => leg.transitLeg)
  const lastRide = itinerary.legs.length - 1 - [...itinerary.legs].reverse().findIndex((leg) => leg.transitLeg)
  const ride = itinerary.legs.slice(firstRide, lastRide + 1).flatMap(legLine)
  const point = ({ lat, lng }: Coordinate) => ({ lat, lng })
  const before = boardFix >= 0 ? trace.slice(0, boardFix + 1).map(point) : []
  const after = alightFix >= 0 && alightFix >= boardFix ? trace.slice(alightFix).map(point) : []
  return [...before, ...ride, ...after]
}
