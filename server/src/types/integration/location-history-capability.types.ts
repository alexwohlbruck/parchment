import type {
  LocationHistory,
  LocationHistoryRequest,
  LocationTracePoint,
  PlaceVisitHistory,
  PlaceVisitHistoryRequest,
} from '../location-history.types'
import { IntegrationCredentials } from './core.types'

export interface LocationHistoryCapability {
  getLocationHistory(
    credentials: IntegrationCredentials,
    request: LocationHistoryRequest,
  ): Promise<LocationHistory>
  /**
   * Aggregate visit history at a coordinate — backs the "You've been here
   * N times" widget on the place-detail page. Resolves by proximity since
   * OSM IDs aren't queryable on Dawarich.
   */
  getPlaceVisitHistory(
    credentials: IntegrationCredentials,
    request: PlaceVisitHistoryRequest,
  ): Promise<PlaceVisitHistory>
  /** Timed fixes recorded between two instants, oldest first. */
  getTrace?(
    credentials: IntegrationCredentials,
    range: { start: Date; end: Date },
  ): Promise<LocationTracePoint[]>
}

// Integration capabilities container
