import { logger } from '../../lib/logger'
import { MemoCache } from '../../lib/memo-cache'
import {
  classifyTransitTrip,
  isTransitCandidate,
  serviceWeekShift,
  shiftItinerary,
  thinTrace,
  type TransitMatch,
} from '../../lib/location/transit-trip-classifier'
import { TransitPriority } from '../../lib/transit/request-gate'
import { TravelMode } from '../../types/unified-routing.types'
import type {
  LocationHistory,
  LocationHistorySegment,
  LocationTracePoint,
} from '../../types/location-history.types'
import { transitRoutingService } from '../directions/transit-routing.service'

const MAX_TRIPS = 8
const BUDGET_MS = 10_000

const matches = new MemoCache<TransitMatch | null>({ max: 1000, ttlMs: 12 * 60 * 60_000 })

export type TraceLoader = (range: { start: Date; end: Date }) => Promise<LocationTracePoint[]>

/**
 * Relabels trips the tracker got wrong as transit rides, with their lines, when the timetable
 * and the fixes agree. Trips not settled within the budget keep the tracker's mode.
 */
export async function labelTransitTrips(
  userId: string,
  history: LocationHistory,
  loadTrace: TraceLoader,
  now = Date.now(),
): Promise<LocationHistory> {
  const candidates = history.entries
    .filter((e): e is LocationHistorySegment => e.type === 'segment' && isTransitCandidate(e))
    .slice(0, MAX_TRIPS)
  if (candidates.length === 0) return history

  const settled = new Map<LocationHistorySegment, TransitMatch>()
  const work = Promise.all(
    candidates.map(async (segment) => {
      const key = `${userId}:${history.source.instanceUrlHash ?? ''}:${segment.id}:${segment.startTime}:${segment.endTime}`
      try {
        const match = await matches.get(key, () => matchTrip(segment, loadTrace, now))
        if (match) settled.set(segment, match)
      } catch (err: any) {
        logger.debug({ err: { message: err?.message } }, 'transit trip match failed')
      }
    }),
  )
  let timer: ReturnType<typeof setTimeout> | undefined
  await Promise.race([work, new Promise((resolve) => (timer = setTimeout(resolve, BUDGET_MS)))])
  clearTimeout(timer)

  for (const [segment, match] of settled) {
    segment.mode = TravelMode.TRANSIT
    segment.transitLegs = match.legs
    segment.geometry = match.geometry
  }
  return history
}

async function matchTrip(
  segment: LocationHistorySegment,
  loadTrace: TraceLoader,
  now: number,
): Promise<TransitMatch | null> {
  const startTime = Date.parse(segment.startTime)
  const endTime = Date.parse(segment.endTime)
  const timed = await loadTrace({ start: new Date(startTime), end: new Date(endTime) }).catch(() => [])
  const trace: LocationTracePoint[] = thinTrace(timed.length >= 2 ? timed : segment.geometry)
  if (trace.length < 2) return null

  const from = trace[0]
  const to = trace[trace.length - 1]
  const shift = serviceWeekShift(startTime, now)
  const response = await transitRoutingService.getIntermodalRoute(
    {
      from: { lat: from.lat, lng: from.lng },
      to: { lat: to.lat, lng: to.lng },
      time: new Date(startTime + shift).toISOString(),
      numItineraries: 5,
      searchWindow: 1800,
      preTransitModes: ['WALK'],
      postTransitModes: ['WALK'],
      maxPreTransitTime: 1200,
      maxPostTransitTime: 1200,
    },
    TransitPriority.Variant,
  )

  return classifyTransitTrip({
    startTime,
    endTime,
    trace,
    itineraries: (response?.itineraries ?? []).map((it) => shiftItinerary(it, shift)),
    alreadyTransit: segment.mode === TravelMode.TRANSIT,
  })
}
