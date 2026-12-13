// Finds the flights in a recorded trip and splits the trip around them.

import * as turf from '@turf/turf'
import { metersBetween } from '../geo/distance'
import { thinTrace } from './transit-trip-classifier'
import { TravelMode, type Coordinate } from '../../types/unified-routing.types'
import type { LocationHistorySegment, LocationTracePoint } from '../../types/location-history.types'

export const FLIGHT_THRESHOLDS = {
  /** Faster than any train between two fixes. */
  minSpeedKmh: 250,
  /** Both fixes at least this high count at a lower speed, for climbs and descents. */
  cruiseAltitudeM: 3_000,
  cruiseMinSpeedKmh: 100,
  minDistanceM: 100_000,
  /** Fast stretches this close together are one flight. */
  mergeWithinMs: 20 * 60_000,
  /** Shorter trips before or after the flight are taxiing or noise. */
  minGroundM: 300,
  arcPointEveryM: 25_000,
} as const

const F = FLIGHT_THRESHOLDS

/** Trips worth loading fixes for. */
export function isFlightCandidate(segment: LocationHistorySegment): boolean {
  return segment.mode === TravelMode.FLIGHT || segment.distance >= F.minDistanceM
}

function airborne(a: LocationTracePoint, b: LocationTracePoint): boolean {
  if (a.time == null || b.time == null || b.time <= a.time) return false
  const kmh = (metersBetween(a, b) / ((b.time - a.time) / 1000)) * 3.6
  if (kmh >= F.minSpeedKmh) return true
  const high = (a.altitude ?? 0) >= F.cruiseAltitudeM && (b.altitude ?? 0) >= F.cruiseAltitudeM
  return high && kmh >= F.cruiseMinSpeedKmh
}

/** Index spans `[start, end]` of the fixes, from the last on the ground before takeoff to the first after landing. */
export function findFlights(trace: LocationTracePoint[]): Array<{ start: number; end: number }> {
  const runs: Array<{ start: number; end: number }> = []
  for (let i = 0; i + 1 < trace.length; i++) {
    if (!airborne(trace[i], trace[i + 1])) continue
    const last = runs[runs.length - 1]
    const near = last && trace[i].time! - trace[last.end].time! <= F.mergeWithinMs
    if (near) last.end = i + 1
    else runs.push({ start: i, end: i + 1 })
  }
  return runs.filter(({ start, end }) => metersBetween(trace[start], trace[end]) >= F.minDistanceM)
}

/** A great-circle arc between the two ends. */
export function flightArc(from: Coordinate, to: Coordinate): Coordinate[] {
  const straight = [
    { lat: from.lat, lng: from.lng },
    { lat: to.lat, lng: to.lng },
  ]
  const npoints = Math.ceil(metersBetween(from, to) / F.arcPointEveryM)
  if (npoints < 3) return straight
  const arc = turf.greatCircle([from.lng, from.lat], [to.lng, to.lat], { npoints })
  if (arc.geometry.type !== 'LineString') return straight
  return arc.geometry.coordinates.map(([lng, lat]) => ({ lat, lng }))
}

function iso(ms: number) {
  return new Date(ms).toISOString()
}

function pathMeters(points: LocationTracePoint[]): number {
  let total = 0
  for (let i = 1; i < points.length; i++) total += metersBetween(points[i - 1], points[i])
  return total
}

function flightPiece(id: string, from: LocationTracePoint, to: LocationTracePoint): LocationHistorySegment {
  return {
    type: 'segment',
    id,
    mode: TravelMode.FLIGHT,
    startTime: iso(from.time!),
    endTime: iso(to.time!),
    duration: Math.round((to.time! - from.time!) / 1000),
    distance: Math.round(metersBetween(from, to)),
    geometry: flightArc(from, to),
    flight: { from: null, to: null },
  }
}

function groundPiece(
  id: string,
  mode: TravelMode,
  points: LocationTracePoint[],
): LocationHistorySegment | null {
  const distance = pathMeters(points)
  if (points.length < 2 || distance < F.minGroundM) return null
  const start = points[0].time!
  const end = points[points.length - 1].time!
  return {
    type: 'segment',
    id,
    mode,
    startTime: iso(start),
    endTime: iso(end),
    duration: Math.round((end - start) / 1000),
    distance: Math.round(distance),
    geometry: thinTrace(points, 300).map(({ lat, lng }) => ({ lat, lng })),
  }
}

/** Where a trip began and ended when its own path is missing: the stays either side. */
export interface TripEnds {
  from?: Coordinate
  to?: Coordinate
}

/**
 * The trip as one flight, judged from its ends, length and time alone, with no fixes.
 * An ongoing trip with no known end counts by its recorded length.
 */
export function wholeTripFlight(segment: LocationHistorySegment, ends: TripEnds = {}): LocationHistorySegment[] | null {
  const from = segment.geometry[0] ?? ends.from
  const to = segment.geometry.length > 1 ? segment.geometry[segment.geometry.length - 1] : ends.to
  if (!from) return null
  const meters = from && to ? metersBetween(from, to) : segment.distance
  const fast = segment.duration > 0 && (meters / segment.duration) * 3.6 >= F.minSpeedKmh
  if (segment.mode !== TravelMode.FLIGHT && !(meters >= F.minDistanceM && fast)) return null
  return [
    {
      ...segment,
      mode: TravelMode.FLIGHT,
      geometry: from && to ? flightArc(from, to) : [from],
      transitLegs: undefined,
      flight: { from: null, to: null },
    },
  ]
}

/**
 * The trip with each flight in it as its own `flight` segment, and the ground either side
 * keeping the trip's mode. Null when nothing in it was flown.
 */
export function splitFlights(
  segment: LocationHistorySegment,
  trace: LocationTracePoint[],
  ends: TripEnds = {},
): LocationHistorySegment[] | null {
  const timed = trace.filter((p) => p.time != null)
  const flights = timed.length >= 2 ? findFlights(timed) : []
  if (flights.length === 0) return wholeTripFlight(segment, ends)

  const groundMode = segment.mode === TravelMode.FLIGHT ? TravelMode.UNKNOWN : segment.mode
  const pieces: LocationHistorySegment[] = []
  let cursor = 0
  flights.forEach(({ start, end }, i) => {
    const before = groundPiece(`${segment.id}-g${i}`, groundMode, timed.slice(cursor, start + 1))
    if (before) pieces.push(before)
    pieces.push(flightPiece(`${segment.id}-f${i}`, timed[start], timed[end]))
    cursor = end
  })
  const after = groundPiece(`${segment.id}-g${flights.length}`, groundMode, timed.slice(cursor))
  if (after) pieces.push(after)

  if (pieces.length === 1) pieces[0].id = segment.id
  pieces[0].fromStopId = segment.fromStopId
  pieces[pieces.length - 1].toStopId = segment.toStopId
  return pieces
}
