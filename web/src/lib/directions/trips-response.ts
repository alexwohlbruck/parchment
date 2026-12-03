import type { Waypoint } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import { type TripsResponse, WaypointType } from '@/types/directions.types'
import { getSearchResultName } from '@/lib/search/search-result'

/** The planner's answer for these waypoints, as the trips the panel lists. */
export function tripsResponse(
  data: any,
  validWaypoints: Waypoint[],
  availableVehicles: Array<{ type: any }>,
  trips: TripsResponse['trips'],
): TripsResponse {
  const serverWaypoints: Array<{ label?: string }> = data.request?.waypoints ?? []
  return {
    request: {
      waypoints: validWaypoints.map((wp, i) => {
        const place = wp.place
        return {
          id: `wp-${i}`,
          coordinate: { lat: wp.lngLat!.lat, lng: wp.lngLat!.lng },
          type:
            i === 0 || i === validWaypoints.length - 1
              ? WaypointType.STOP
              : WaypointType.VIA,
          name: (place ? getSearchResultName(place as Place) : '') || serverWaypoints[i]?.label || '',
          // Pass through the full Place for POI rendering in the trip timeline
          ...(place ? { place } : {}),
        }
      }),
      availableVehicles: availableVehicles.map(v => v.type),
      maxOptions: 5,
      includeWalking: true,
      preferences: { optimize: 'time', alternatives: true },
    },
    trips,
    earliestStart:
      data.trips[0]?.trip.earliestStartTime || new Date().toISOString(),
    latestEnd:
      data.trips[0]?.trip.latestEndTime ||
      new Date(Date.now() + 3600000).toISOString(),
    metadata: data.metadata,
  }
}
