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
  RouteInstruction,
  RouteLeg,
  RouteEdgeSegment,
  RouteHazard,
  RouteHazardKind,
  RouteSummary,
  Route,
} from '@server/types/unified-routing.types'

export { WaypointType, TravelMode } from '@server/types/unified-routing.types'

import type {
  TripOption as ServerTripOption,
  TripsResponse as ServerTripsResponse,
} from '@server/types/unified-routing.types'
import type { TripSegmentView } from '@/lib/directions/trip-response'

/** A planned trip as the client holds it: the server's option with the mapped segments. */
export type TripOption = Omit<ServerTripOption, 'segments'> & { segments: TripSegmentView[] }

export type TripsResponse = Omit<ServerTripsResponse, 'trips'> & { trips: TripOption[] }
