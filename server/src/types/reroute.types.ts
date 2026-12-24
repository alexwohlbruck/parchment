import type {
  RouteInstruction,
  RouteEdgeSegment,
  RouteStructure,
  Coordinate,
  DrivingSide,
  InstructionLanePlan,
  LaneGeometry,
} from './unified-routing.types'
import type { Language } from '../lib/i18n/languages'
import { type RouteMetrics } from '../lib/directions/route-metrics'

export type RerouteMode = 'walking' | 'cycling' | 'driving'

export interface RerouteRequest {
  position: { lat: number; lng: number }
  heading?: number
  speed?: number
  destination: { lat: number; lng: number }
  mode: RerouteMode
  routingPreferences?: Record<string, unknown>
  language?: Language
}

export interface RerouteSegment {
  mode: RerouteMode
  hazards?: import('./unified-routing.types').RouteHazard[]
  duration: number
  distance: number
  geometry: Coordinate[]
  instructions: RouteInstruction[]
  edgeSegments?: RouteEdgeSegment[]
  structures?: RouteStructure[]
  drivingSide?: DrivingSide
  laneGeometry?: LaneGeometry
  lanePlan?: InstructionLanePlan[]
}

export interface RouteAlternative extends RerouteSegment {
  metrics: RouteMetrics
}
