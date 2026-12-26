/**
 * Per-region packages that let the app search, show departures and plan trips
 * with no connection. Barrelman builds them for a bounding box; the native apps
 * read the same files. Coordinates are WGS 84, rounded to 6 decimals.
 */

import type { RouteStructure } from './unified-routing.types'

export type PackageBounds = [west: number, south: number, east: number, north: number]

export const OFFLINE_PACKAGE_VERSION = 1

export type OfflinePackageKind = 'places' | 'timetable' | 'streets'

interface PackageHeader {
  version: typeof OFFLINE_PACKAGE_VERSION
  bounds: PackageBounds
  generatedAt: string
}

export interface PackagePlaceAddress {
  housenumber?: string
  street?: string
  unit?: string
  city?: string
  state?: string
  postcode?: string
}

export interface PackageTransitRoute {
  shortName: string
  color?: string
  type: number
}

/** A named place or transit stop. `id` is an OSM id (`node/1`) or `stop/<feedId>/<stopId>`. */
export interface PackagePlace {
  id: string
  name: string
  /** Primary preset category, e.g. `amenity/cafe`. */
  category: string | null
  lng: number
  lat: number
  address?: PackagePlaceAddress
  /** OSM `opening_hours` syntax. */
  hours?: string
  phone?: string
  website?: string
  transit?: { feedId: string; stopId: string; routes: PackageTransitRoute[] }
  /** Added by the Parchment server: the preset's name and icon in the request's language. */
  placeType?: string
  icon?: string
  iconPack?: 'lucide' | 'maki'
}

export interface PlacesPackage extends PackageHeader {
  places: PackagePlace[]
}

export interface TimetableFeed {
  id: string
  timezone: string
}

export interface TimetableStop {
  feed: number
  stopId: string
  name: string
  lng: number
  lat: number
  /** Index of the parent station in `stops`, when the station is also in the region. */
  parent?: number
}

export interface TimetableRoute {
  feed: number
  routeId: string
  shortName: string
  longName: string
  /** GTFS `route_type`. */
  type: number
  color?: string
  textColor?: string
  agency?: string
}

/** Trips that call at the same stops in the same order, for one route and headsign. */
export interface TimetablePattern {
  route: number
  headsign: string
  directionId?: number
  /** Indexes into `stops`, only the calls inside the region. */
  stops: number[]
}

export interface TimetableTrip {
  pattern: number
  tripId: string
  /** Bit `d` is set when the trip runs on the service day `startDate + d`. */
  days: number
  /**
   * Arrival then departure at each of the pattern's stops, in seconds after the
   * service day's noon minus 12 h (GTFS time), delta-encoded: the first value is
   * absolute, each following one is the difference from the previous.
   */
  times: number[]
}

export interface TimetablePackage extends PackageHeader {
  /** First service day, `YYYYMMDD`. */
  startDate: string
  days: number
  feeds: TimetableFeed[]
  stops: TimetableStop[]
  routes: TimetableRoute[]
  patterns: TimetablePattern[]
  trips: TimetableTrip[]
  /** Walking transfers between stops: `[from, to, seconds]`, indexes into `stops`. */
  transfers: [number, number, number][]
}

export const STREET_FLAGS = {
  FOOT: 1,
  BIKE: 2,
  /** Cyclists may only ride from `from` to `to`. */
  BIKE_FORWARD_ONLY: 4,
  /** Cyclists may only ride from `to` to `from`. */
  BIKE_BACKWARD_ONLY: 8,
  STEPS: 16,
  /** A cycleway, or a road with a bike lane or track. */
  BIKE_LANE: 32,
  /** A path or footway away from traffic. */
  CAR_FREE: 64,
  /** A busy road: primary, secondary or trunk. */
  BUSY: 128,
  CAR: 256,
  /** Cars may only drive from `from` to `to`. */
  CAR_FORWARD_ONLY: 512,
  /** Cars may only drive from `to` to `from`. */
  CAR_BACKWARD_ONLY: 1024,
} as const

/** Road class of a driving edge, 4 bits at `ROAD_CLASS_SHIFT` of its flags. */
export const ROAD_CLASS_SHIFT = 11
export const ROAD_CLASS_MASK = 0xf
/** Tagged `maxspeed` in km/h, 8 bits at `MAXSPEED_SHIFT` of its flags; 0 when untagged. */
export const MAXSPEED_SHIFT = 15
export const MAXSPEED_MASK = 0xff

export const ROAD_CLASS = {
  OTHER: 0,
  MOTORWAY: 1,
  TRUNK: 2,
  PRIMARY: 3,
  SECONDARY: 4,
  TERTIARY: 5,
  UNCLASSIFIED: 6,
  RESIDENTIAL: 7,
  LIVING_STREET: 8,
  SERVICE: 9,
  LINK: 10,
} as const

/** km/h by `ROAD_CLASS`, for edges with no `maxspeed`. */
export const ROAD_CLASS_DEFAULT_SPEED_KMH = [30, 105, 85, 65, 55, 45, 40, 30, 10, 15, 45] as const

export const STREET_RESTRICTION_KIND = { NO: 0, ONLY: 1 } as const

export type EdgeStructure = RouteStructure & { edge: number }

/**
 * A walk and bike street graph, or with `profile: 'driving'` a driving one.
 * Integers are coordinates × 1e6.
 *
 * - `nodes`: flat `[lng, lat, …]`, delta-encoded across the whole array per axis.
 * - `edges`: flat records of 6 — `from`, `to` (node indexes), length in
 *   decimetres, `STREET_FLAGS`, index into `names` or -1, and the number of
 *   intermediate shape points.
 * - `shapes`: the intermediate points of every edge in order, flat
 *   `[lng, lat, …]`, each delta-encoded from the previous point of its edge
 *   (the first from the edge's `from` node).
 * - `restrictions` (driving only): flat records of 3 — from edge, to edge
 *   (edge indexes), `STREET_RESTRICTION_KIND`. The via node is the node the
 *   two edges share.
 */
export interface StreetsPackage extends PackageHeader {
  nodes: number[]
  edges: number[]
  shapes: number[]
  names: string[]
  profile?: 'driving'
  restrictions?: number[]
  /**
   * The edges on a bridge, in a tunnel or under a roof, by edge index, with
   * distances in metres from the edge's `from` node. An edge travelled the other
   * way has them back to front. An edge not listed is on the ground; a package
   * without the list, built before there was one, says nothing about its edges.
   */
  structures?: EdgeStructure[]
}

export const STREET_EDGE_STRIDE = 6
export const STREET_RESTRICTION_STRIDE = 3
