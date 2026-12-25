import type {
  TransitDeparture,
  TransitStopInfo,
  TransitTransferStation,
  SourceReference,
} from '../../types/place.types'
import {
  DEFAULT_BARRELMAN_TIMEOUT_MS,
  resolveBarrelmanConfig,
} from '../integrations/barrelman/barrelman.service'
import {
  resolveBoardWindow,
  shapeBoard,
} from '../../lib/transit/departure-board'
import { logError, logger } from '../../lib/logger'
import { riderHeadsign } from '../../lib/transit/headsign'

/** How many runs to reach for when the window came back empty. */
const NEXT_SERVICE_DEPARTURES = 5

interface BarrelmanDeparture {
  tripId: string
  serviceDate?: string
  route: { id: string; feedId: string; shortName?: string; longName?: string; type: number; color?: string; textColor?: string; agencyId?: string; agencyName?: string }
  headsign?: string
  directionLabel?: string
  directionId?: string
  departureTime: string
  arrivalTime: string
  scheduledDepartureTime: string
  scheduledArrivalTime: string
  delay?: number
  realTime: boolean
  cancelled: boolean
  mode: string
  tripOrigin?: string
  tripDestination?: string
}

interface BarrelmanStopDepartures {
  stop: {
    stopId: string; feedId: string; name: string; code?: string
    lat: number; lng: number; timezone: string; distance?: number
    /** `transfer` marks a connecting station under another name, returned
     *  because `transfers=true` was asked for. Absent means this station. */
    via?: 'station' | 'transfer'
    feedOnestopId?: string
    /** GTFS parent station, when the board's stop is a platform of one. */
    parentStation?: string
  }
  departures: BarrelmanDeparture[]
  hasMore?: boolean
}

/** Barrelman's departure shape → the client's. The stop's timezone rides along
 *  on each run, since the board labels days in the stop's local time. */
function adaptDeparture(dep: BarrelmanDeparture, timezone: string): TransitDeparture {
  const headsign = riderHeadsign(dep.headsign, dep.tripDestination, dep.route.longName)
  return {
    departureTime: dep.departureTime,
    arrivalTime: dep.arrivalTime,
    departureAt: dep.departureTime,
    arrivalAt: dep.arrivalTime,
    scheduledDepartureTime: dep.scheduledDepartureTime,
    scheduledArrivalTime: dep.scheduledArrivalTime,
    serviceDate: dep.serviceDate,
    timezone,
    delay: dep.delay,
    realTime: dep.realTime,
    headsign,
    direction: headsign,
    ...(dep.directionLabel && { directionLabel: dep.directionLabel }),
    trip: {
      id: dep.tripId,
      headsign: dep.headsign,
      directionId: dep.directionId ? Number(dep.directionId) : undefined,
      routeId: dep.route.id,
    },
    route: {
      id: dep.route.id,
      shortName: dep.route.shortName,
      longName: dep.route.longName,
      color: dep.route.color,
      textColor: dep.route.textColor,
      type: dep.route.type,
      agencyId: dep.route.agencyId,
    },
    agency: dep.route.agencyName ? {
      id: dep.route.agencyId || '',
      name: dep.route.agencyName,
    } : undefined,
  }
}

/**
 * Fetch transit departure data from Barrelman (MOTIS stoptimes).
 *
 * Accepts either coordinates (lat/lng) or feedId+stopId. Barrelman
 * finds nearby GTFS stops, queries MOTIS for timetable data, and
 * enriches with route colors from the GTFS database.
 */
export async function fetchTransitDepartures(
  params: {
    lat: number; lng: number; feedId?: string; stopId?: string
    routeTypes?: string; name?: string; complex?: boolean
  },
  options?: { limit?: number; windowMinutes?: number },
): Promise<{
  departures: TransitDeparture[]
  /** The stations a rider can transfer to, each with its own board. */
  transferStations: TransitTransferStation[]
  stopInfo?: { name?: string; code?: string; feedId?: string; stopId?: string; parentStation?: string; timezone?: string }
  routes?: TransitStopInfo['routes']
  hasMore: boolean
  sources: SourceReference[]
}> {
  const board = resolveBoardWindow(options?.windowMinutes)
  const limit = options?.limit ?? board.events

  const config = resolveBarrelmanConfig()
  if (!config?.host) {
    logger.debug('[Widget/Transit] Barrelman not configured')
    return { departures: [], transferStations: [], hasMore: false, sources: [] }
  }

  const headers: Record<string, string> = {}
  if (config.apiKey) headers['Authorization'] = `Bearer ${config.apiKey}`

  /** One call to Barrelman. `windowMinutes` omitted means "no time bound". */
  async function requestStops(events: number, windowMinutes?: number) {
    const queryParams = new URLSearchParams({
      lat: String(params.lat),
      lng: String(params.lng),
      n: String(events),
    })
    if (params.feedId) queryParams.set('feedId', params.feedId)
    if (params.stopId) queryParams.set('stopId', params.stopId)
    if (params.routeTypes) queryParams.set('routeTypes', params.routeTypes)
    if (params.name) queryParams.set('name', params.name)
    // One board per station in the interchange, for a tap on a merged label.
    if (params.complex) queryParams.set('complex', 'true')
    // Connections are worth their times, not just their names — a rider
    // changing here wants to know when the 4 leaves, not that it exists.
    queryParams.set('transfers', 'true')
    if (windowMinutes) queryParams.set('windowMinutes', String(windowMinutes))

    const response = await fetch(`${config!.host}/transit/departures?${queryParams}`, {
      headers,
      signal: AbortSignal.timeout(DEFAULT_BARRELMAN_TIMEOUT_MS),
    })
    if (!response.ok) {
      logError(`[Widget/Transit] Barrelman returned ${response.status}`)
      return null
    }
    return await response.json() as BarrelmanStopDepartures[]
  }

  try {
    logger.debug(`[Widget/Transit] Fetching departures from Barrelman at (${params.lat}, ${params.lng})`)
    let stopResults = await requestStops(limit, board.windowMinutes)
    if (!stopResults) return { departures: [], transferStations: [], hasMore: false, sources: [] }

    // Nothing at all in the window — the stop is shut for the night, or the
    // service is seasonal. Reach past the window rather than render an empty
    // board: "next departure tomorrow 6:00 AM" is the answer the rider wants.
    // Only when EVERY stop is empty, so one dormant neighbour can't drop a run
    // weeks out into a board that is otherwise busy.
    if (stopResults.every((s) => !s.departures.length)) {
      const beyond = await requestStops(NEXT_SERVICE_DEPARTURES)
      if (beyond?.some((s) => s.departures.length)) stopResults = beyond
    }

    // A connecting station's runs are a different answer from this station's,
    // so they are shaped into their own board. Merging them would put a train
    // leaving Brooklyn Bridge–City Hall under Chambers St's departures and
    // claim it departs from here, which is the whole distinction.
    const ownStops = stopResults.filter((s) => s.stop.via !== 'transfer')
    const transferStops = stopResults.filter((s) => s.stop.via === 'transfer')

    // Merge every nearby stop into one board — soonest first, capped per
    // route + direction so a frequent line can't crowd out an hourly one.
    const primaryStop = ownStops[0]?.stop ?? stopResults[0]?.stop
    const asBoard = (rows: BarrelmanStopDepartures[]) =>
      rows.map((stopResult) => ({
        hasMore: stopResult.hasMore,
        departures: stopResult.departures.map((dep) => adaptDeparture(dep, stopResult.stop.timezone)),
      }))

    const { departures: allDepartures, hasMore } = shapeBoard(asBoard(ownStops), board)

    // One entry per connecting station, not one flat list: a connection is a
    // place, and "the R leaves in 6 minutes" only helps once you know it
    // leaves from Court St. Stations sharing a name are the same station drawn
    // twice — Barrelman returns a board per platform group — so they merge, on
    // the same case-and-punctuation fold it groups by.
    const foldName = (n: string) =>
      n.toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim()

    const byName = new Map<string, BarrelmanStopDepartures[]>()
    for (const row of transferStops) {
      const key = foldName(row.stop.name)
      byName.set(key, [...(byName.get(key) ?? []), row])
    }

    const transferStations: TransitTransferStation[] = [...byName.values()]
      .map((rows) => ({
        name: rows[0].stop.name,
        feedId: rows[0].stop.feedId,
        stopId: rows[0].stop.stopId,
        lat: rows[0].stop.lat,
        lng: rows[0].stop.lng,
        feedOnestopId: rows.find((r) => r.stop.feedOnestopId)?.stop.feedOnestopId,
        departures: shapeBoard(asBoard(rows), board).departures,
      }))
      .filter((s) => s.departures.length)

    logger.debug(`[Widget/Transit] Got ${allDepartures.length} departures from ${stopResults.length} stop(s)`)

    const sources: SourceReference[] = allDepartures.length > 0
      ? [{ id: 'barrelman', name: 'GTFS Timetable' }]
      : []

    // All lines serving the stop — aggregated across its station complex
    // (agency transfers.txt), not just the routes departing soon. The
    // "N Q R W S 1 2 3 7" badge row for a station like Times Sq.
    let routes: TransitStopInfo['routes']
    if (primaryStop) {
      try {
        const routesQuery = new URLSearchParams({
          feedId: primaryStop.feedId,
          stopId: primaryStop.stopId,
          // Bus connections outside the door are not in any transfers.txt —
          // that file is scoped to one feed — so Barrelman finds them by
          // proximity, and proximity needs the point.
          lat: String(params.lat),
          lng: String(params.lng),
        })
        // A tap on the single symbol a map draws over an interchange is a
        // question about the interchange: its lines are the place's own, not
        // connections from it. Without this the badge row under a merged
        // Brooklyn Bridge–City Hall label reads 4 5 6 and files the J and Z
        // as connections, which is the answer for a tap on one station.
        if (params.complex) routesQuery.set('complex', 'true')

        const routesRes = await fetch(
          `${config.host}/transit/routes?${routesQuery}`,
          { headers, signal: AbortSignal.timeout(DEFAULT_BARRELMAN_TIMEOUT_MS) },
        )
        if (routesRes.ok) {
          const rows = await routesRes.json() as Array<{
            routeId: string; routeShortName?: string; routeLongName?: string
            routeType?: number; routeColor?: string; routeTextColor?: string
            via?: 'station' | 'transfer' | 'nearby'; distanceM?: number
          }>
          routes = rows.map((r) => ({
            id: r.routeId,
            shortName: r.routeShortName,
            longName: r.routeLongName,
            color: r.routeColor,
            textColor: r.routeTextColor,
            type: r.routeType,
            // Whether the line calls here, is reached by an in-station
            // transfer, or runs from a stop within walking distance. All
            // three belong in a station's line-up and they do not mean the
            // same thing; older instances send neither.
            via: r.via ?? 'station',
            distanceM: r.distanceM,
          }))
        }
      } catch {
        // Route list is an enhancement — departures still render without it
      }
    }

    return {
      departures: allDepartures,
      transferStations,
      stopInfo: primaryStop ? {
        name: primaryStop.name,
        code: primaryStop.code,
        feedId: primaryStop.feedId,
        stopId: primaryStop.stopId,
        parentStation: primaryStop.parentStation,
        timezone: primaryStop.timezone,
      } : undefined,
      routes,
      hasMore,
      sources,
    }
  } catch (error) {
    logError('[Widget/Transit] Barrelman departure fetch failed', error)
    return { departures: [], transferStations: [], hasMore: false, sources: [] }
  }
}
