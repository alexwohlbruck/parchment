import {
  RouteRequest,
  MatrixRequest,
  MatrixResponse,
  UnifiedRoute,
  RouteLanes,
  RouteLanesRequest,
  RoutePointHazard,
  RoutePointHazardsRequest,
} from '../unified-routing.types'

export interface RoutingCapability {
  getRoute(request: RouteRequest): Promise<UnifiedRoute>
  getMatrix?(request: MatrixRequest): Promise<MatrixResponse>
  /** Lane-level geometry and lane plans for a driven route; null where the engine has none. */
  getLanes?(request: RouteLanesRequest): Promise<RouteLanes | null>
  /** Hazards read from OSM tags along a route; null where the engine has none. */
  getHazards?(request: RoutePointHazardsRequest): Promise<RoutePointHazard[] | null>
  
  // Metadata about what this routing engine supports
  metadata?: RoutingCapabilityMetadata
}

// Support level for each routing preference
// 'range' = engine supports 0-1 float values (render as 5-stop slider)
// 'boolean' = engine only supports on/off (render as toggle switch)
// 'full' = engine takes the value as-is (enum or unbounded number)
// false = engine does not support this preference
export type PreferenceSupportLevel = 'range' | 'boolean' | 'full' | false

// Metadata describing routing engine capabilities
export interface RoutingCapabilityMetadata {
  // Supported routing preferences with support levels
  supportedPreferences: {
    // Range preferences (0-1 float, displayed as 5-stop slider or boolean toggle)
    highways?: PreferenceSupportLevel      // driving: use_highways
    tolls?: PreferenceSupportLevel         // driving: use_tolls
    ferries?: PreferenceSupportLevel       // all modes: use_ferry
    hills?: PreferenceSupportLevel         // walking/cycling: use_hills
    surfaceQuality?: PreferenceSupportLevel // cycling: avoid_bad_surfaces
    litPaths?: PreferenceSupportLevel      // walking: use_lit
    safetyVsSpeed?: PreferenceSupportLevel // cycling: use_roads

    // Boolean preferences
    shortest?: PreferenceSupportLevel
    preferHOV?: PreferenceSupportLevel
    wheelchairAccessible?: PreferenceSupportLevel

    // Numeric/enum preferences
    cyclingSpeed?: PreferenceSupportLevel
    walkingSpeed?: PreferenceSupportLevel
    bicycleType?: PreferenceSupportLevel

    // Transit
    maxWalkDistance?: PreferenceSupportLevel
    maxTransfers?: PreferenceSupportLevel
  }

  // Supported travel modes
  supportedModes: string[]

  // Route optimization types supported
  supportedOptimizations?: string[]

  // Additional features
  features?: {
    alternatives?: boolean
    traffic?: boolean
    elevation?: boolean
    instructions?: boolean
    matrix?: boolean
    transit?: boolean
  }

  // Limits
  limits?: {
    maxWaypoints?: number
    maxAlternatives?: number
  }
}
