import { logger } from '../../lib/logger'
import { isFlightCandidate, splitFlights } from '../../lib/location/flight-detection'
import { TravelMode, type Coordinate } from '../../types/unified-routing.types'
import type {
  LocationHistory,
  LocationHistoryFlightEnd,
  LocationHistorySegment,
  LocationTracePoint,
} from '../../types/location-history.types'
import { airportNear, placesAt } from './timeline-places.service'
import type { TraceLoader } from './transit-trips.service'

const MAX_TRIPS = 6
const BUDGET_MS = 8_000

async function flightEnd(at: Coordinate): Promise<LocationHistoryFlightEnd | null> {
  const airport = await airportNear(at).catch(() => null)
  const name = airport?.name?.value
  if (airport && name) return { name, code: airport.tags?.iata ?? airport.tags?.icao ?? null }
  const places = await placesAt(at).catch(() => [])
  const city = places.map((p) => p.address?.value?.locality?.trim()).find(Boolean)
  return city ? { name: city, code: null } : null
}

async function nameEnds(pieces: LocationHistorySegment[]) {
  await Promise.all(
    pieces
      .filter((p) => p.mode === TravelMode.FLIGHT)
      .map(async (p) => {
        const [from, to] = await Promise.all([flightEnd(p.geometry[0]), flightEnd(p.geometry[p.geometry.length - 1])])
        p.flight = { from, to }
      }),
  )
}

/**
 * Splits the flights out of recorded trips, with the airports at each end, so they draw as
 * arcs and never reach transit matching. Trips not settled within the budget are left as they were.
 */
export async function labelFlights(history: LocationHistory, loadTrace?: TraceLoader): Promise<LocationHistory> {
  const candidates = history.entries
    .filter((e): e is LocationHistorySegment => e.type === 'segment' && isFlightCandidate(e))
    .slice(0, MAX_TRIPS)
  if (candidates.length === 0) return history

  const settled = new Map<LocationHistorySegment, LocationHistorySegment[]>()
  const work = Promise.all(
    candidates.map(async (segment) => {
      try {
        const range = { start: new Date(segment.startTime), end: new Date(segment.endTime) }
        const trace: LocationTracePoint[] = loadTrace ? await loadTrace(range).catch(() => []) : []
        const pieces = splitFlights(segment, trace)
        if (!pieces) return
        settled.set(segment, pieces)
        await nameEnds(pieces)
      } catch (err: any) {
        logger.debug({ err: { message: err?.message } }, 'flight detection failed')
      }
    }),
  )
  let timer: ReturnType<typeof setTimeout> | undefined
  await Promise.race([work, new Promise((resolve) => (timer = setTimeout(resolve, BUDGET_MS)))])
  clearTimeout(timer)

  history.entries = history.entries.flatMap((e) => (e.type === 'segment' && settled.get(e)) || [e])
  return history
}
