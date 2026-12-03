export interface TransitDeparture {
  arrivalTime?: string // ISO time string
  departureTime?: string // ISO time string
  /**
   * Absolute ISO 8601 timestamp combining service_date + departureTime
   * (or arrivalTime). Lets the client compute "minutes until / since"
   * without the bare HH:mm:ss having to be disambiguated as today vs
   * tomorrow. Optional for back-compat with adapters that don't supply it.
   */
  arrivalAt?: string
  departureAt?: string
  /** Service date the departure belongs to, in the stop's local timezone (YYYY-MM-DD). */
  serviceDate?: string
  /** IANA timezone of the stop, used to interpret HH:mm:ss correctly. */
  timezone?: string
  scheduledArrivalTime?: string
  scheduledDepartureTime?: string
  delay?: number // in seconds
  realTime?: boolean
  headsign?: string
  direction?: string
  /** What the platform's signs call this direction ("Uptown & The Bronx"), where known. */
  directionLabel?: string
  stopSequence?: number
  trip: {
    id: string
    shortName?: string
    headsign?: string
    directionId?: number
    blockId?: string
    routeId: string
  }
  route: {
    id: string
    shortName?: string
    longName?: string
    color?: string
    textColor?: string
    type?: number // GTFS route type
    agencyId?: string
  }
  agency?: {
    id: string
    name?: string
    url?: string
    timezone?: string
    phone?: string
  }
}

/** A station reachable on foot from this one, with what leaves from it. */
export interface TransitTransferStation {
  name: string
  feedId?: string
  stopId?: string
  lat?: number
  lng?: number
  /** The feed's transit.land onestop id. Portolan keys its station index by
   *  `<onestop>:<stop_id>`, so this plus `stopId` is what resolves this
   *  station to the OSM object the map opens — a name cannot, since three
   *  stations are called "Chambers St". */
  feedOnestopId?: string
  departures: TransitDeparture[]
}

export interface TransitStopInfo {
  /** @deprecated Use stopId/feedId or coordinates instead */
  onestopId?: string
  /** @deprecated Use stopId/feedId or coordinates instead */
  onestopIds?: string[]
  /** GTFS stop ID (from Barrelman/MOTIS) */
  stopId?: string
  /** GTFS parent station, when the stop is a platform of one. What the
   *  agency's alerts name — they inform stations, not platforms. */
  parentStation?: string
  /** GTFS feed ID (from Barrelman/MOTIS) */
  feedId?: string
  /** Coordinates for spatial stop lookup */
  lat?: number
  lng?: number
  name?: string
  code?: string
  description?: string
  timezone?: string
  wheelchairBoarding?: number
  departures?: TransitDeparture[]
  /** The stations a rider can transfer to, each with its own board.
   *
   *  Kept per-station rather than merged into one list: a connection is a
   *  place, and "the R leaves in 6 minutes" is only useful once you know it
   *  leaves from Court St. Stations sharing a name are one entry, since that
   *  is the same station drawn twice. */
  transferStations?: TransitTransferStation[]
  /** How far ahead `departures` reaches, in minutes. */
  windowMinutes?: number
  /** More runs exist past the window — the board can offer to load them. */
  hasMore?: boolean
  routes?: Array<{
    id: string
    shortName?: string
    longName?: string
    color?: string
    textColor?: string
    type?: number
    /** `station` — the line calls here. `transfer` — it calls at a station
     *  connected to this one, reachable without leaving the paid area.
     *  `nearby` — it calls at a stop within walking distance that no feed
     *  joins to this station, which is the only way a subway station's bus
     *  connections can be found: `transfers.txt` is scoped to one feed, so
     *  neither operator's file can reference the other's stops. Says nothing
     *  about whether the connection is free. */
    via?: 'station' | 'transfer' | 'nearby'
    /** Metres to the stop, for `nearby` lines only. */
    distanceM?: number
  }>
}

/**
 * Live availability for a shared-mobility dock (bikeshare / scootershare),
 * sourced from a GBFS `station_status` feed via Barrelman. Powers the
 * bikeshare widget on a rental-dock place detail.
 */
export interface BikeshareStatus {
  systemId: string
  stationId: string
  name: string
  /** Network/operator label for attribution, e.g. "Citi Bike". */
  systemName?: string | null
  operator?: string | null
  /** Total docks at the station (bikes + free docks), when known. */
  capacity: number | null
  /** Classic (human-powered) bikes ready to rent. */
  bikesAvailable: number
  /** Electric bikes ready to rent. */
  ebikesAvailable: number
  /** Scooters ready to rent (for scooter docks). */
  scootersAvailable: number
  /** Empty docks available to return a vehicle. */
  docksAvailable: number
  isRenting: boolean
  isReturning: boolean
  /** ISO timestamp the operator last reported this station. */
  lastReported: string | null
}

/**
 * A GTFS line from barrelman search — carries the (feedId, routeId) pair the
 * /transit endpoints are keyed by, so the client can open the route detail.
 */
export interface TransitLineRef {
  feedId: string
  feedOnestopId?: string | null
  routeId: string
  shortName?: string | null
  longName?: string | null
  routeType?: number | null
  mode?: string | null
  color?: string | null
  textColor?: string | null
  agency?: string | null
}

/**
 * A GTFS stop from barrelman search that OSM does not cover. The onestop id +
 * stop id pair is the portolan stop-index key, letting the client double-check
 * for an OSM object before falling back to a name+coords place view.
 */
export interface TransitStopRef {
  feedId: string
  feedOnestopId?: string | null
  stopId: string
  mode?: string | null
}
