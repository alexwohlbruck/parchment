/**
 * A plan from Wicker Park to Cloud Gate in Millennium Park: the Blue Line to
 * Washington, the Blue into the Green at Clark/Lake, the 56 Milwaukee bus, a
 * Divvy down Milwaukee Avenue, the whole way on your own bike, the Blue Line
 * with a Divvy for the last mile, and the drive in to the park's garage. Times are
 * minutes from `anchorMs`, so "Leave in N min" reads sensibly whenever the
 * page is opened.
 *
 * Line colours are CTA's own (its branding standards): Blue 00A1DE, Green
 * 009B3A, and the grey 565A5C its feed gives every bus route. Fares are Ventra's: $2.50 on the L (the Blue-to-Green
 * change is inside the fare gates), $2.25 on the bus; Divvy's single ride is
 * $1 to unlock and $0.18 a minute.
 *
 * Each segment carries its line on the map (`geometry/chicago-trips.geo.json`):
 * the walks, rides and drive routed over OpenStreetMap's streets, the L and
 * the 56 cut from their OpenStreetMap route relations between the stops, so a
 * map beside the list draws them as the app draws a plan.
 */
import type { SharedMobilityDetails } from '@server/types/trip.types'
import type { DepartureProfile } from '@server/types/departure-profile.types'
import {
  TravelMode,
  WaypointType,
  type RouteWaypoint,
  type TimelineSegment,
  type TripOption,
  type TripsResponse,
} from '@/types/directions.types'
import legs from './geometry/chicago-trips.geo.json'

type Leg =
  | 'walkToDamen' | 'blueToWashington' | 'walkWashington' | 'blueToClarkLake' | 'greenToWabash'
  | 'walkWabash' | 'walkToBus' | 'bus56' | 'walkFromBus' | 'walkToDivvy' | 'divvy' | 'walkFromDivvy'
  | 'ownBike' | 'walkClarkLakeDivvy' | 'divvyLake' | 'drive' | 'walkGarage'

/** A leg's line, as the planner sends it: points of `{ lat, lng }`. */
function line(leg: Leg) {
  const feature = legs.features.find(f => f.properties.leg === leg)
  return (feature?.geometry.coordinates ?? []).map(([lng, lat]) => ({ lat, lng }))
}
const on = (leg: Leg) => ({ geometry: line(leg) })

/**
 * What the planner actually sends on a segment, beyond the declared type:
 * the walk's folded-in wait, the platform's direction sign, and the bike
 * share it rides. The list reads all three.
 */
type PlannedSegment = TimelineSegment & {
  waitSeconds?: number
  directionLabel?: string
  sharedMobilityDetails?: SharedMobilityDetails
}

const CTA = 'Chicago Transit Authority'

const LINES = {
  blue: { lineName: 'Blue', lineColor: '00A1DE', lineTextColor: 'FFFFFF', headsign: 'Forest Park', routeType: 'subway' },
  green: { lineName: 'Green', lineColor: '009B3A', lineTextColor: 'FFFFFF', headsign: 'Cottage Grove', routeType: 'subway' },
  '56': { lineName: '56', lineColor: '565A5C', lineTextColor: 'FFFFFF', headsign: 'Michigan/Washington', routeType: 'bus' },
} as const

const ORIGIN: RouteWaypoint = {
  coordinate: { lat: 41.9083, lng: -87.6773 },
  type: WaypointType.STOP,
  name: 'Wicker Park',
}
const DESTINATION: RouteWaypoint = {
  coordinate: { lat: 41.8827, lng: -87.6233 },
  type: WaypointType.STOP,
  name: 'Cloud Gate, Millennium Park',
}

const L_FARE = 2.5
const BUS_FARE = 2.25

export function chicagoTripOptions(anchorMs: number): TripsResponse {
  const at = (min: number) => new Date(anchorMs + min * 60_000)
  const iso = (min: number) => at(min).toISOString()
  let n = 0

  /** One segment from `from` to `to`, in minutes after the anchor. */
  function seg(
    mode: TravelMode,
    from: number,
    to: number,
    distance: number,
    extra: Partial<PlannedSegment> = {},
  ): PlannedSegment {
    return {
      id: `seg-${++n}`,
      type: 'route',
      legIndex: 0,
      mode,
      startTime: at(from),
      endTime: at(to),
      duration: Math.round((to - from) * 60),
      distance,
      ...extra,
    }
  }

  const walk = (from: number, to: number, distance: number, waitMin = 0) =>
    seg(TravelMode.WALKING, from, to, distance, waitMin ? { waitSeconds: waitMin * 60 } : {})

  function ride(
    line: keyof typeof LINES,
    from: number,
    to: number,
    distance: number,
    stops: [string, string],
  ) {
    const { routeType, ...rest } = LINES[line]
    return seg(TravelMode.TRANSIT, from, to, distance, {
      ...rest,
      routeType,
      agencyName: CTA,
      departureStop: { name: stops[0] },
      arrivalStop: { name: stops[1] },
    })
  }

  /**
   * Runs of the first ride, `headway` minutes apart. `slackSec` is the
   * tightest change on the trip, when it has one.
   */
  function profile(leaveBy: number, board: number, arrive: number, headway: number[], slackSec?: number, at?: string): DepartureProfile {
    let offset = 0
    const runs = [0, ...headway].map(gap => {
      offset += gap
      return {
        leaveBy: iso(leaveBy + offset),
        departAt: iso(board + offset),
        arriveAt: iso(arrive + offset),
        live: true,
        ...(slackSec != null && { minTransferSlackSec: slackSec, tightestTransferAt: at }),
      }
    })
    return { runs, plannedRunIndex: 0, validUntil: iso(leaveBy + offset + 10) }
  }

  function trip(
    rank: number,
    mode: TravelMode,
    segments: PlannedSegment[],
    rest: Partial<TripOption> = {},
  ): TripOption {
    const start = segments[0].startTime
    const end = segments[segments.length - 1].endTime
    return {
      id: `trip-${rank}`,
      mode,
      rank,
      provider: 'parchment',
      isRecommended: rank === 1,
      startTime: start,
      endTime: end,
      summary: {
        totalDuration: Math.round((end.getTime() - start.getTime()) / 1000),
        totalDistance: segments.reduce((sum, s) => sum + (s.distance ?? 0), 0),
      },
      segments: segments as unknown as TripOption['segments'],
      ...rest,
    }
  }

  const usd = (amount: number) => ({ total: { currency: 'USD', amount } })

  const trips: TripOption[] = [
    // The Blue Line from Damen into the Loop, then east along Washington.
    trip(1, TravelMode.TRANSIT, [
      { ...walk(2, 9, 550, 1), ...on('walkToDamen') },
      { ...ride('blue', 9, 21, 5_600, ['Damen', 'Washington']), ...on('blueToWashington') },
      { ...walk(21, 33, 850), ...on('walkWashington') },
    ], { departureProfile: profile(2, 9, 33, [7, 8]), cost: usd(L_FARE) }),

    // The Blue to Clark/Lake, then the Green two stops to Washington/Wabash.
    trip(2, TravelMode.TRANSIT, [
      { ...walk(2, 9, 550, 1), ...on('walkToDamen') },
      { ...ride('blue', 9, 19, 5_000, ['Damen', 'Clark/Lake']), ...on('blueToClarkLake') },
      walk(19, 23, 150, 2),
      { ...ride('green', 23, 26, 1_100, ['Clark/Lake', 'Washington/Wabash']), ...on('greenToWabash') },
      { ...walk(26, 31, 400), ...on('walkWabash') },
    ], { departureProfile: profile(2, 9, 31, [7, 8], 120, 'Clark/Lake'), cost: usd(L_FARE) }),

    // The 56 down Milwaukee Avenue and east along Washington Street.
    trip(3, TravelMode.TRANSIT, [
      { ...walk(3, 6, 200, 1), ...on('walkToBus') },
      { ...ride('56', 6, 38, 6_000, ['Milwaukee & North/Damen', 'Washington & Michigan']), ...on('bus56') },
      { ...walk(38, 42, 300), ...on('walkFromBus') },
    ], { departureProfile: profile(3, 6, 42, [10, 10]), cost: usd(BUS_FARE) }),

    // A Divvy from the dock by the park, down the Milwaukee Avenue bike lanes,
    // docked across Michigan Avenue from the park.
    trip(4, TravelMode.CYCLING, [
      { ...walk(0, 3, 200), ...on('walkToDivvy') },
      seg(TravelMode.CYCLING, 3, 28, 5_900, {
        ...on('divvy'),
        vehicleType: 'bike',
        sharedMobilityDetails: {
          provider: 'Divvy',
          stationName: 'Damen Ave & Pierce Ave',
          toStationName: 'Michigan Ave & Washington St',
          vehicleType: 'bike',
          propulsionType: 'human',
          availableVehicles: 7,
          availableDocks: 12,
          pricing: { currency: 'USD', unlockPrice: 1, perMinuteRate: 0.18, estimatedCost: 1 + 25 * 0.18, planName: 'Single Ride' },
        },
      }),
      { ...walk(28, 31, 250), ...on('walkFromDivvy') },
    ], { vehicleType: 'bike', cost: usd(1 + 25 * 0.18) }),

    // Your own bike, the same way: Chicago is flat.
    trip(5, TravelMode.CYCLING, [
      seg(TravelMode.CYCLING, 0, 26, 6_100, {
        ...on('ownBike'),
        vehicleType: 'bike',
        totalElevationGain: 6,
        totalElevationLoss: 12,
      }),
    ], { vehicleType: 'bike' }),

    // The Blue to Clark/Lake, then a Divvy from the dock at the station along
    // Lake Street and down Michigan Avenue, instead of changing trains.
    trip(6, TravelMode.TRANSIT, [
      { ...walk(2, 9, 550, 1), ...on('walkToDamen') },
      { ...ride('blue', 9, 19, 5_000, ['Damen', 'Clark/Lake']), ...on('blueToClarkLake') },
      { ...walk(19, 21, 120), ...on('walkClarkLakeDivvy') },
      seg(TravelMode.CYCLING, 21, 28, 1_700, {
        ...on('divvyLake'),
        vehicleType: 'bike',
        sharedMobilityDetails: {
          provider: 'Divvy',
          stationName: 'Clark St & Lake St',
          toStationName: 'Michigan Ave & Washington St',
          vehicleType: 'bike',
          propulsionType: 'human',
          availableVehicles: 9,
          availableDocks: 14,
          pricing: { currency: 'USD', unlockPrice: 1, perMinuteRate: 0.18, estimatedCost: 1 + 7 * 0.18, planName: 'Single Ride' },
        },
      }),
      { ...walk(28, 31, 250), ...on('walkFromDivvy') },
    ], { departureProfile: profile(2, 9, 31, [7, 8]), cost: usd(L_FARE + 1 + 7 * 0.18) }),

    // Driving: down Milwaukee and Randolph to the Millennium Park garage,
    // then up the stairs into the park.
    trip(7, TravelMode.DRIVING, [
      seg(TravelMode.DRIVING, 0, 21, 6_600, { ...on('drive'), vehicleType: 'car' }),
      { ...walk(21, 26, 400), ...on('walkGarage') },
    ], { vehicleType: 'car' }),
  ]

  return {
    request: { waypoints: [ORIGIN, DESTINATION], departureTime: at(0) },
    trips,
    earliestStart: at(0),
    latestEnd: at(42),
    metadata: { providers: ['parchment'], processingTime: 840 },
  }
}
