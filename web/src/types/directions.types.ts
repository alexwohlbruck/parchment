export type {
  Location,
  Directions,
  ValhallaRouteRequest,
} from '@server/types/valhalla.types'

export type {
  TripsRequest,
  TimelineSegment,
  RouteWaypoint,
  RoutingPreferences,
  RouteLeg,
  RouteEdgeSegment,
  RouteStructure,
  RouteHazard,
  RouteHazardKind,
  RouteSummary,
  Route,
  SurfaceCategory,
} from '@server/types/unified-routing.types'

export { WaypointType, TravelMode } from '@server/types/unified-routing.types'

import type {
  RouteInstruction as ServerRouteInstruction,
  TripOption as ServerTripOption,
  TripsResponse as ServerTripsResponse,
} from '@server/types/unified-routing.types'
import type { TripSegmentView } from '@/lib/directions/trip-response'

/** Steps the client adds to a route itself: boarding a ride, and the way through a station. */
export const CLIENT_STEP_TYPES = ['board', 'enterStation', 'exitStation', 'escalator', 'elevator', 'stairs'] as const
export type ClientStepType = (typeof CLIENT_STEP_TYPES)[number]

/** An instruction from the server, or one of the steps the client adds. */
export type RouteInstruction = Omit<ServerRouteInstruction, 'type'> & { type: ServerRouteInstruction['type'] | ClientStepType }

/** A planned trip as the client holds it: the server's option with the mapped segments. */
export type TripOption = Omit<ServerTripOption, 'segments'> & { segments: TripSegmentView[] }

export type TripsResponse = Omit<ServerTripsResponse, 'trips'> & { trips: TripOption[] }
