// Unified Routing Types for Parchment
// Supports: Valhalla, OSRM, GraphHopper, OpenRouteService, OpenTripPlanner, Google Maps

import type { Place } from './place.types'
import type { DepartureProfile } from './departure-profile.types'
import type { StationGuidance } from './station-guidance.types'
import type { CarriedVehicle } from './trip.types'

export interface Coordinate {
  lng: number
  lat: number
  elevation?: number // meters above sea level
}

// Travel modes standardized across providers
export enum TravelMode {
  DRIVING = 'driving',
  WALKING = 'walking',
  CYCLING = 'cycling',
  TRANSIT = 'transit',
  MOTORCYCLE = 'motorcycle',
  TRUCK = 'truck',
  /** Recorded history only; never a routing mode. */
  FLIGHT = 'flight',
  /** Recorded history only: the tracker couldn't tell how the trip was made. */
  UNKNOWN = 'unknown',
}

// Waypoint types for different use cases
export enum WaypointType {
  STOP = 'stop', // Regular destination
  VIA = 'via', // Route modifier waypoint
  TRANSFER = 'transfer', // Transit transfer point
  HAZARD = 'hazard', // Point/area to avoid
}

export interface RouteWaypoint {
  id?: string
  coordinate: Coordinate
  type: WaypointType
  name?: string
  /**
   * The place this stop stands for, when it is one. Carried through the plan
   * so the trip timeline and the map markers can render the stop the way the
   * rest of the app renders a place, rather than as a numbered dot.
   */
  place?: Partial<Place> | null

  // Time constraints
  arrivalTime?: Date
  departureTime?: Date
  serviceTime?: number // minutes at waypoint

  // Routing hints
  heading?: number // preferred direction (0-360)
  radius?: number // search radius in meters
  street?: string // snap onto this street when one is near
}

export interface VehicleConfig {
  id: string
  name: string
  mode: TravelMode

  // Physical constraints
  height?: number // meters
  width?: number // meters
  weight?: number // kg
  length?: number // meters
  axleLoad?: number // kg

  // Preferences
  avoidTolls?: boolean
  avoidHighways?: boolean
  maxSpeed?: number // km/h

  // Vehicle type for filtering
  vehicleType: 'car' | 'bike' | 'scooter' | 'motorcycle' | 'truck' | 'walking'
}

export interface RoutingPreferences {
  optimize?: 'time' | 'distance' | 'balanced'
  alternatives?: boolean
  maxAlternatives?: number

  // Higher values = more willingness to use that feature
  highways?: number       // driving: 0=avoid highways, 1=prefer highways
  tolls?: number          // driving: 0=avoid tolls, 1=don't care
  ferries?: number        // all modes: 0=avoid ferries, 1=prefer ferries
  hills?: number          // walking/cycling: 0=avoid hills, 1=prefer hills
  surfaceQuality?: number // cycling: 0=any surface, 1=paved only
  litPaths?: number       // walking: 0=don't care, 1=strongly prefer lit
  safetyVsSpeed?: number  // cycling: 0=safest (prefer paths), 1=fastest (prefer roads)

  shortest?: boolean
  preferHOV?: boolean
  wheelchairAccessible?: boolean

  cyclingSpeed?: number   // kph (5-60)
  walkingSpeed?: number   // kph (0.5-10)
  bicycleType?: string    // Road, City, Mountain

  maxWalkDistance?: number  // meters
  maxTransfers?: number

  avoidTolls?: boolean
  avoidHighways?: boolean
  avoidFerries?: boolean
  avoidUnpaved?: boolean

  customModelOverride?: string  // JSON string — if set, replaces auto-generated custom_model

  providerOptions?: Record<string, any>
}

export interface RouteRequest {
  waypoints: RouteWaypoint[]
  mode: TravelMode
  vehicle?: VehicleConfig
  preferences?: RoutingPreferences

  // Response options
  includeInstructions?: boolean
  includeGeometry?: boolean
  geometryFormat?: 'geojson' | 'polyline'

  // Localization (for turn-by-turn instructions)
  language?: import('../lib/i18n/languages').Language

  // Timing
  departureTime?: Date

  /** Compass bearing the traveller is already moving in at the first waypoint. */
  startHeading?: number

  // Provider selection
  preferredProvider?: string
  requestId?: string
}

export type RouteHazardKind =
  | 'crosswalk'
  | 'traffic_signals'
  | 'uncontrolled_crossing'
  | 'rail_crossing'
  | 'tunnel'
  | 'ford'
  | 'ferry'
  | 'steep_grade'
  | 'steps'
  | 'dismount'
  | 'rough_surface'
  | 'shared_space'
  | 'sharp_curve'
  | 'stop'
  | 'give_way'
  | 'tram_tracks'
  | 'tram_crossing'
  | 'unlit'
  | 'flood_prone'
  | 'icy_bridge'
  | 'school_zone'
  | 'traffic_calming'
  | 'no_sidewalk'
  | 'low_clearance'
  | 'toll'
  | 'speed_camera'
  | 'movable_bridge'
  | 'bike_lane_end'
  | 'bike_lane_start'
  | 'bike_track_start'
  | 'hazard'

/** Something a route passes through that's worth knowing about, placed by distance along its segment. */
export interface RouteHazard {
  kind: RouteHazardKind
  severity: 'low' | 'medium' | 'high'
  startDistance: number
  /** Present for stretches (a tunnel, a steep grade); absent for points. */
  endDistance?: number
  coordinate: Coordinate
  /** Finer detail, e.g. a crosswalk's `marked` / `unmarked` / `uncontrolled`. */
  variant?: string
  /** Comfort and convenience kinds, shown to premium members only. Safety kinds never are. */
  premium?: boolean
}

/** What a maneuver is, the same for every routing engine; the direction is in `InstructionModifier`. A keep is `continue` with a slight modifier. */
export const INSTRUCTION_TYPES = ['start', 'continue', 'turn', 'roundabout', 'ramp', 'exit', 'merge', 'ferry', 'destination'] as const
export type InstructionType = (typeof INSTRUCTION_TYPES)[number]

export const INSTRUCTION_MODIFIERS = ['left', 'right', 'straight', 'slight-left', 'slight-right', 'sharp-left', 'sharp-right', 'u-turn'] as const
export type InstructionModifier = (typeof INSTRUCTION_MODIFIERS)[number]

/** A stretch's surface, grouped from OSM `surface` values the same way for every routing engine. */
export const SURFACE_CATEGORIES = ['paved_smooth', 'paved', 'paved_rough', 'compacted', 'gravel', 'dirt', 'path', 'unknown'] as const
export type SurfaceCategory = (typeof SURFACE_CATEGORIES)[number]

export interface RouteInstruction {
  type: InstructionType
  text: string
  coordinate: Coordinate
  distance: number // meters to next instruction
  duration: number // seconds to next instruction
  heading?: number
  streetName?: string
  /** Set when `streetName` is the street beside an unnamed sidewalk rather than the way's own name. */
  streetNameSource?: StreetNameSource
  /** Route number of the road, e.g. "I 85" */
  streetRef?: string

  // Turn details
  modifier?: InstructionModifier
  exitNumber?: number // for roundabouts
  /** A motorway exit's posted number, e.g. "12A". */
  exitRef?: string
  /** Where the signs at the maneuver point, e.g. "Downtown, Brooklyn". */
  destination?: string

  // Elevation and surface data (for bike/pedestrian modes)
  elevation?: number // meters above sea level
  elevationGain?: number // meters gained in this segment
  elevationLoss?: number // meters lost in this segment
  maxElevation?: number // highest point in this segment
  minElevation?: number // lowest point in this segment
  surface?: string // road surface type
  roadClass?: string // classification of the road
}

/** Per-edge attributes mapped to distance along the route */
/** `tag`: the sidewalk's own is_sidepath:of:name or street:name; `geometry`: the street found running beside it. */
export type StreetNameSource = 'tag' | 'geometry'

export type OverpassKind = 'road' | 'rail'

/** Metres along the segment, above sea level in the terrain's datum, and above the ground; a height is null where not known. */
export type StructurePoint = [distance: number, height: number | null, above: number | null]

/**
 * A stretch on a bridge, in a tunnel or under a roof, or on the ground on the way down from a bridge.
 * The elevation of a segment's points stays the ground's; the path itself runs at `profile`.
 */
export interface RouteStructure {
  startDistance: number // meters from the segment's start
  endDistance: number
  kind: 'bridge' | 'tunnel' | 'covered' | 'ground'
  layer?: number
  ways: number[] // OSM way ids
  deck?: string // the bridge deck drawn there
  source?: 'surveyed' | 'mapped' | 'estimated'
  profile?: StructurePoint[] // absent where the height is not known
}

export interface RouteEdgeSegment {
  startDistance: number     // meters from leg start
  endDistance: number       // meters from leg start
  surface?: SurfaceCategory
  roadClass?: string        // motorway | trunk | primary | secondary | tertiary | residential | cycleway | footway | track | path | steps | etc.
  roadEnvironment?: string  // road | ferry | bridge | tunnel
  roadAccess?: string       // destination | delivery | private | no | etc.
  bikeNetwork?: string      // international | national | regional | local | other
  getOffBike?: boolean      // whether cyclist must dismount
  smoothness?: string       // excellent | good | intermediate | bad | very_bad | horrible
  trackType?: string        // grade1 | grade2 | grade3 | grade4 | grade5
  cycleway?: string         // track | lane | separate | no
  averageSlope?: number     // signed decimal percent (positive = uphill)
  maxSlope?: number         // signed decimal percent
  averageSpeed?: number     // km/h — actual routing speed used
  bikePriority?: number     // 0–1 — GraphHopper's bike-friendliness (higher = safer/friendlier)
  bikeSuitability?: number  // 0–100 — Barrelman's comfort score for the way, as on the bike suitability layer
  bikeFacility?: string     // Barrelman's bike facility for the way: path | track | cyclestreet | buffered_lane | lane | shared_path | busway | advisory | shoulder | sharrow | none
  crossing?: string         // GH Crossing EV: MISSING | TRAFFIC_SIGNALS | MARKED | UNMARKED | UNCONTROLLED | RAILWAY | RAILWAY_BARRIER
  osmWayId?: number         // the OSM way the edge belongs to
  country?: string          // ISO 3166-1 alpha-3
  streetName?: string       // the street an unnamed sidewalk runs beside
  streetNameSource?: StreetNameSource
  crossingName?: string     // the road a crosswalk crosses
  overpass?: OverpassKind   // set beneath a road or railway passing over the route
  state?: string            // the state or province the edge is in
  inPark?: boolean          // on foot, inside a park
  parkName?: string
  plaza?: boolean           // across a plaza or other pedestrian area, on a path the router draws through it
  crossingIsland?: boolean  // a crosswalk with a refuge island partway across
  buttonOperated?: boolean  // a signalled crosswalk that waits for its push button
  crossingDiagonal?: boolean // a crosswalk cutting diagonally across a junction, for an all-way walk phase
  passage?: 'building' | 'arcade' | 'indoor' // a walkway through or under a building
  cyclewaySide?: 'left' | 'right' | 'both' // which side of the road its bike lane is on
  entrance?: StationEntrance // the edge starts at a station entrance
  level?: string            // the OSM level of an indoor walkway, e.g. "-1" or "2"
  conveying?: boolean       // an escalator or moving walkway
  elevator?: boolean        // the edge is an elevator ride

  // Legacy fields (Valhalla compat — will be removed)
  use?: string
  cycleLane?: string
  shoulder?: boolean
  speedLimit?: number
  laneCount?: number
  weightedGrade?: number
  meanElevation?: number
}

export type DrivingSide = 'right' | 'left'

export type LaneArrow = 'left' | 'slight-left' | 'through' | 'slight-right' | 'right' | 'uturn'

export interface Lane {
  arrows: LaneArrow[]
  /** Leads on to the maneuver. */
  valid: boolean
  recommended: boolean
}

/** The approach lanes at a maneuver, left to right as the driver sees them. */
export interface LanePlan {
  lanes: Lane[]
}

/** A lane plan for one of a segment's instructions. */
export interface InstructionLanePlan extends LanePlan {
  instruction: number
}

/** A driven route drawn in its lanes; `measures[i]` is the distance along the segment's geometry that coordinate stands for. */
export interface LaneGeometry {
  /** Alternative positions for maps that place a two-way road's divider on its way. */
  dividerCoordinates?: [lng: number, lat: number][]
  coordinates: [lng: number, lat: number][]
  measures: number[]
}

export interface RouteLanesRequest {
  coordinates: [lng: number, lat: number][]
  ways: { from: number; to: number; osmWayId: number }[]
  maneuvers: { distance: number; turn?: string }[]
  country?: string
  /** `bike` rides the bike lane, or beside the traffic, and has no lane plan. */
  profile: LanesProfile
}

export type LanesProfile = 'car' | 'bike'

export type PointHazardsProfile = 'car' | 'bike' | 'foot'

/** What barrelman's /route/hazards takes: a street segment's line and who travels it. */
export interface RoutePointHazardsRequest {
  coordinates: [lng: number, lat: number][]
  profile: PointHazardsProfile
}

/** A hazard barrelman read from OSM tags along a route, by metres along the line sent. */
export interface RoutePointHazard {
  kind: string
  distance: number
  endDistance?: number
  coordinate: [lng: number, lat: number]
  osm: string
  detail?: string
}

/** Lane offsets are metres to the right of the route in travel order, including contraflow and left-hand traffic. */
export interface RouteLaneWay {
  direction: 'forward' | 'backward'
  osmWayId: number
  from: number
  to: number
  lanes: { index: number; offset: number; width: number; bike: boolean; bus: boolean; turns: string[] }[]
  entryLane: number | null
  exitLane: number | null
}

export interface RouteLanes {
  ways?: RouteLaneWay[]
  drivingSide: DrivingSide
  lanePlan: { maneuver: number; distance?: number; turn?: string; lanes: { turns: string[]; valid: boolean; recommended: boolean }[] }[]
  laneGeometry: { coordinates: [number, number][]; measures: number[] } | null
}

export interface RouteLeg {
  startWaypoint: RouteWaypoint
  endWaypoint: RouteWaypoint
  mode: TravelMode

  distance: number // meters
  duration: number // seconds
  geometry: Coordinate[]

  instructions: RouteInstruction[]

  // Route characteristics
  hasTolls?: boolean
  hasHighways?: boolean
  hasFerries?: boolean

  // Elevation data (for bike/pedestrian modes)
  totalElevationGain?: number // total meters climbed
  totalElevationLoss?: number // total meters descended
  maxElevation?: number // highest point on this leg
  minElevation?: number // lowest point on this leg

  // Per-edge surface/road/safety data
  edgeSegments?: RouteEdgeSegment[]
  /** Absent where they were not looked up; empty where the path stays on the ground. */
  structures?: RouteStructure[]

  // Traffic
  durationInTraffic?: number

  // Transit info
  transitInfo?: {
    lineName?: string
    agencyName?: string
    mode: TravelMode
  }
}

export interface RouteSummary {
  totalDistance: number // meters
  totalDuration: number // seconds
  totalDurationInTraffic?: number

  // Absent when the engine does not report them
  hasTolls?: boolean
  hasHighways?: boolean
  hasFerries?: boolean

  // Elevation data (for bike/pedestrian modes)
  totalElevationGain?: number // total meters climbed
  totalElevationLoss?: number // total meters descended
  maxElevation?: number // highest point on route
  minElevation?: number // lowest point on route

  departureTime?: Date
  arrivalTime?: Date

  // Costs
  tollCost?: { currency: string; amount: number }
  fuelCost?: { currency: string; amount: number }
}

export interface Route {
  id?: string
  summary: RouteSummary
  legs: RouteLeg[]
  geometry: Coordinate[]
  boundingBox: [number, number, number, number] // [minLng, minLat, maxLng, maxLat]

  // Quality metrics
  confidence?: number // 0-1
  rank?: number // among alternatives

  // Provider info
  provider: string
  createdAt: Date
}

export interface Trip {
  id?: string
  request: RouteRequest
  routes: Route[]

  // Metadata
  primaryProvider: string
  providers: string[]
  createdAt: Date
  processingTime: number // milliseconds

  errors?: Array<{
    provider: string
    message: string
  }>
}

export interface UnifiedRoute {
  routes: Route[]
  metadata: {
    provider: string
    requestId?: string
    processingTime: number
    attribution?: string[]
  }
  errors?: Array<{
    code: string
    message: string
  }>
}

// Timeline and Trip Planning Types
export interface TimelineSegment extends StationGuidance {
  id: string
  type: 'route' | 'waiting' | 'transfer'
  legIndex?: number
  mode: TravelMode
  vehicleType?: 'car' | 'bike' | 'scooter' | 'motorcycle' | 'truck' | 'walking'
  vehicleId?: string // Reference to user's vehicle

  // Timing
  startTime: Date
  endTime: Date
  duration: number // seconds

  // Route information
  distance?: number // meters
  instructions?: RouteInstruction[]
  geometry?: Coordinate[]

  // Elevation data
  totalElevationGain?: number // meters
  totalElevationLoss?: number // meters
  maxElevation?: number // meters
  minElevation?: number // meters

  // Per-edge surface/road/safety data
  edgeSegments?: RouteEdgeSegment[]
  /** Absent where they were not looked up; empty where the path stays on the ground. */
  structures?: RouteStructure[]

  // Transit specific
  lineName?: string
  lineColor?: string
  lineTextColor?: string
  lineLongName?: string
  headsign?: string
  vehicleNumber?: string
  agencyName?: string
  agencyId?: string
  routeType?: string
  tripId?: string
  departureStop?: { name: string; id?: string }
  arrivalStop?: { name: string; id?: string }
  intermediateStops?: Array<{ name: string; id?: string }>
  transitDetails?: any
  fare?: {
    currency: string
    amount: number
  }

  hazards?: RouteHazard[]

  // Status
  isRecommended?: boolean
  confidence?: number // 0-1
}

export interface TripOption {
  id: string
  mode: TravelMode
  vehicleType?: 'car' | 'bike' | 'scooter' | 'motorcycle' | 'truck' | 'walking'
  vehicleId?: string

  // Overall trip info
  summary: RouteSummary
  segments: TimelineSegment[]

  // Timeline positioning
  startTime: Date
  endTime: Date

  // Trip characteristics
  isRecommended?: boolean
  rank: number // 1 = best option
  provider: string

  // Costs and environmental impact
  cost?: {
    fuel?: { currency: string; amount: number }
    tolls?: { currency: string; amount: number }
    parking?: { currency: string; amount: number }
    total?: { currency: string; amount: number }
  }
  co2Emissions?: number // kg

  departureProfile?: DepartureProfile
  /** The car or bike the rider still has on arrival; see `TripResponse.vehicleInHand`. */
  vehicleInHand?: CarriedVehicle | null
}

export interface TripsRequest {
  waypoints: RouteWaypoint[]

  // Available vehicles/modes
  availableVehicles?: string[] // ['car', 'bike', 'scooter']
  userVehicles?: VehicleConfig[] // User's personal vehicles

  // Timing preferences
  departureTime?: Date
  arrivalTime?: Date

  // Trip options
  maxOptions?: number // Max number of alternatives per mode
  includeWalking?: boolean // Always include walking as fallback

  // Routing preferences
  preferences?: RoutingPreferences

  // Request metadata
  requestId?: string
}

export interface TripsResponse {
  request: TripsRequest
  trips: TripOption[]

  // Timeline bounds for UI
  earliestStart: Date
  latestEnd: Date

  metadata: {
    providers: string[]
    processingTime: number
    requestId?: string
  }

  // Errors for individual modes/providers
  errors?: Array<{
    mode: TravelMode
    vehicleType?: string
    provider: string
    message: string
  }>
}

export interface StationEntrance {
  name?: string
  ref?: string
}
