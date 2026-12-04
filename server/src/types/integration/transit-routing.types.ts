import type { EntrancePurpose } from '../../lib/transit/entrance-choice'
import type { StationGuidance } from '../station-guidance.types'
import type { TransitPriority } from '../../lib/transit/request-gate'
import type { StopBoard } from '../../lib/transit/route-options'
import { TransitDeparture } from '../place.types'

export interface TransitDataCapability {
  getDepartures(onestopId: string, options?: {
    next?: number // seconds
    startTime?: string
    endTime?: string
    limit?: number
  }): Promise<TransitDeparture[]>
}

/**
 * Transit routing capability — stop-to-stop transit routing via MOTIS.
 *
 * Separate from ROUTING (street routing via GraphHopper) because transit
 * routing uses a fundamentally different engine and data model (GTFS +
 * RAPTOR algorithm vs OSM graph + contraction hierarchies).
 */
export interface StationEntrance {
  osmId: string
  name: string | null
  description: string | null
  wheelchair: string | null
  level: string | null
  /** Access point type: subway_entrance, train_station_entrance, railway_crossing, highway_crossing */
  accessType: string
  lat: number
  lon: number
  distanceM: number
  /** The entrance's own OSM `ref`, where mapped. */
  ref?: string | null
  /** Where the entrance is, from the streets around it: "Broadway & West 28th Street · NW corner". */
  cornerLabel?: string | null
  /** False for an exit-only entrance; null or absent when unknown. */
  entryAllowed?: boolean | null
  /** False for an entry-only entrance; null or absent when unknown. */
  exitAllowed?: boolean | null
}

export interface EntranceQuery {
  maxDistanceM?: number
  wheelchair?: boolean
  purpose?: EntrancePurpose
  limit?: number
}

export interface TransitRoutingCapability {
  getTransitRoute(request: TransitRouteRequest): Promise<TransitRouteResponse>
  getIntermodalRoute?(
    request: IntermodalRouteRequest,
    priority?: TransitPriority,
  ): Promise<TransitRouteResponse>
  getRoutesForStop(feedId: string, stopId: string): Promise<StopRouteResult[]>
  getNearestEntrance?(lat: number, lon: number, maxDistanceM?: number, wheelchair?: boolean, purpose?: EntrancePurpose): Promise<StationEntrance | null>
  /** Every entrance near a coordinate, nearest first; null when the provider can't list them. */
  findEntrances?(lat: number, lon: number, query: EntranceQuery): Promise<StationEntrance[] | null>
  /** Departure boards for one stop's station, from `time` for `windowMinutes`. */
  getStopDepartures?(query: StopDeparturesQuery): Promise<StopBoard[] | null>
}

export interface StopDeparturesQuery {
  feedId: string
  stopId: string
  /** ISO 8601 start of the window. */
  time: string
  windowMinutes: number
  n: number
}

export interface TransitRouteRequest {
  from: { lat: number; lng: number }
  to: { lat: number; lng: number }
  /** ISO 8601 datetime */
  time?: string
  /** If true, time is the desired arrival time */
  arriveBy?: boolean
  numItineraries?: number
  searchWindow?: number
  transitModes?: string[]
  maxWalkDistance?: number
  maxTransfers?: number
  wheelchair?: boolean
}

export interface IntermodalRouteRequest extends TransitRouteRequest {
  /** Modes for first mile (coordinate → first transit stop). Default: ['WALK'] */
  preTransitModes?: string[]
  /** Modes for last mile (last transit stop → coordinate). Default: ['WALK'] */
  postTransitModes?: string[]
  /** Direct (non-transit) modes to also compute. Default: ['WALK'] */
  directModes?: string[]
  /** Max duration (s) for direct (non-transit) connections. Barrelman
   *  defaults to 3600 when directModes is set (MOTIS's 1800 is too tight). */
  maxDirectTime?: number
  /** Max first-mile time in seconds (default 900) */
  maxPreTransitTime?: number
  /** Max last-mile time in seconds (default 900) */
  maxPostTransitTime?: number
  /** Filter rental vehicles to specific form factors (BICYCLE, SCOOTER_STANDING, etc.) */
  preTransitRentalFormFactors?: string[]
  postTransitRentalFormFactors?: string[]
  /** Minutes reserved per interchange (transfer penalty). Barrelman defaults to 3. */
  additionalTransferTime?: number
  /** Keep only trips that allow bike carriage. Read from GTFS `bikes_allowed`,
   *  where "no information" counts as no — a feed that omits it yields nothing. */
  requireBikeTransport?: boolean
}

export interface TransitRouteResponse {
  itineraries: TransitItinerary[]
  metadata?: {
    searchWindow: number
    nextPageCursor?: string
    prevPageCursor?: string
    /** Set when the provider actually enforced `requireBikeTransport`. Absent
     *  from a provider too old to know the flag, which would otherwise have
     *  ignored it and returned rides the bike may not be allowed on. */
    requireBikeTransport?: boolean
  }
}

export interface TransitItinerary {
  duration: number
  startTime: string
  endTime: string
  walkTime: number
  transitTime: number
  waitingTime: number
  walkDistance: number
  transfers: number
  legs: TransitLeg[]
  /** Total fare from GTFS fare data (via MOTIS). Undefined if no fare data available. */
  fare?: {
    currency: string
    amount: number
  }
}

export interface TransitLeg extends StationGuidance {
  mode: string
  from: TransitLegPlace
  to: TransitLegPlace
  startTime: string
  endTime: string
  duration: number
  distance: number
  geometry?: { type: 'LineString'; coordinates: [number, number][] }
  transitLeg: boolean
  routeShortName?: string
  routeLongName?: string
  routeColor?: string
  routeTextColor?: string
  agencyName?: string
  agencyId?: string
  tripId?: string
  headsign?: string
  routeId?: string
  intermediateStops?: TransitLegPlace[]
  realTime?: boolean
  departureDelay?: number
  arrivalDelay?: number
  rentalProvider?: string
  rentalStationName?: string
  rentalFormFactor?: string
  rentalStationId?: string
  rentalSystemId?: string
  /** Estimated fare from the operator's GBFS pricing feed, when published. */
  rentalPricing?: {
    currency: string
    unlockPrice: number
    perMinuteRate: number
    perKmRate: number
    planName?: string
    estimatedCost: number
  }
}

export interface TransitLegPlace {
  name: string
  lat: number
  lng: number
  stopId?: string
  arrival?: string
  departure?: string
  platformCode?: string
}

export interface StopRouteResult {
  routeId: string
  feedId: string
  routeShortName: string | null
  routeLongName: string | null
  routeType: number
  routeColor: string | null
  routeTextColor: string | null
  agencyName: string | null
  /** `station` calls here; `transfer` is reached in-system via transfers.txt. */
  via?: 'station' | 'transfer' | 'nearby'
}
