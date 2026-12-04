import { api } from '@/lib/api'
import type { RouteDetail } from '@/types/transit.types'

export interface TripStopTime {
  stopId: string
  /** GTFS parent station, when the run predicts against a platform. */
  parentStation?: string
  arrivalTime?: string
  departureTime?: string
}

export interface ServiceAtStops {
  running?: Record<string, string[]>
  feedOnestopId?: string
}

export async function fetchRouteDetail(feedId: string, routeId: string): Promise<RouteDetail> {
  const { data } = await api.get<RouteDetail>('/transit/route-detail', {
    params: { feedId, routeId },
  })
  return data
}

export async function fetchServiceAtStops(
  feedId: string,
  stopIds: string[],
): Promise<ServiceAtStops> {
  const { data } = await api.get<ServiceAtStops>('/transit/service-at-stops', {
    params: { feedId, stopIds: stopIds.join(',') },
  })
  return data
}

export async function fetchTripStops(
  feedId: string,
  tripId: string,
): Promise<{ stops: TripStopTime[] }> {
  const { data } = await api.get<{ stops: TripStopTime[] }>('/transit/trip-stops', {
    params: { feedId, tripId },
  })
  return data
}
