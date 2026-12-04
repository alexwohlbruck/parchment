/**
 * The hurry meter's trip in Boston, for a map to draw: along Beacon Street,
 * right onto Park Street and down into the station, then the Red Line toward
 * Alewife, out to Harvard. The walk is routed over OpenStreetMap's streets
 * and the ride cut from the Red Line's OpenStreetMap route relation
 * (`geometry/boston-park-street.geo.json`).
 */
import {
  TravelMode,
  WaypointType,
  type TimelineSegment,
  type TripsResponse,
} from '@/types/directions.types'
import legs from './geometry/boston-park-street.geo.json'

const line = (leg: 'walk' | 'red') =>
  (legs.features.find(f => f.properties.leg === leg)?.geometry.coordinates ?? []).map(([lng, lat]) => ({ lat, lng }))

export const BOSTON_TRIP_ID = 'boston-red-line'

export function bostonParkStreetPlan(anchorMs: number): TripsResponse {
  const at = (min: number) => new Date(anchorMs + min * 60_000)
  const walk = line('walk')
  const red = line('red')
  const segments: TimelineSegment[] = [
    {
      id: 'seg-walk',
      type: 'route',
      legIndex: 0,
      mode: TravelMode.WALKING,
      startTime: at(0),
      endTime: at(7),
      duration: 7 * 60,
      distance: 580,
      geometry: walk,
    },
    {
      id: 'seg-red',
      type: 'route',
      legIndex: 0,
      mode: TravelMode.TRANSIT,
      startTime: at(7),
      endTime: at(17),
      duration: 10 * 60,
      distance: 5_200,
      geometry: red,
      lineName: 'RL',
      lineColor: 'DA291C',
      lineTextColor: 'FFFFFF',
      headsign: 'Alewife',
      routeType: 'subway',
      agencyName: 'MBTA',
      departureStop: { name: 'Park Street' },
      arrivalStop: { name: 'Harvard' },
    } as TimelineSegment,
  ]
  const [start, end] = [walk[0]!, red[red.length - 1]!]
  return {
    request: {
      waypoints: [
        { coordinate: start, type: WaypointType.STOP, name: 'Beacon Street' },
        { coordinate: end, type: WaypointType.STOP, name: 'Harvard' },
      ],
      departureTime: at(0),
    },
    trips: [
      {
        id: BOSTON_TRIP_ID,
        mode: TravelMode.TRANSIT,
        rank: 1,
        provider: 'parchment',
        isRecommended: true,
        startTime: at(0),
        endTime: at(17),
        summary: { totalDuration: 17 * 60, totalDistance: 5_780 },
        segments,
      },
    ],
    earliestStart: at(0),
    latestEnd: at(17),
    metadata: { providers: ['parchment'], processingTime: 0 },
  } as TripsResponse
}
