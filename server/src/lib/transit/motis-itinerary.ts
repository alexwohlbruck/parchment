import type { Mode, SharedMobilityDetails, TransitDetails, TransitStop, TripSegment } from '../../types/trip.types'
import { CO2_PER_METER, pathMeters } from '../directions/trip/stats'
import { offersRouteOptions } from '../directions/trip/interchangeable-trips'
import { metersBetween } from '../geo/distance'
import { bearingDeg } from './entrance-direction'
import { routeTypeForMotisMode } from './motis-mode'
import { riderHeadsign } from './headsign'

/**
 * What makes two itineraries the same ride: the vehicles boarded, not just
 * the lines. Two departures of one routing are different options, and the
 * queries list them in no useful order, so a line-only key kept whichever
 * came first and could discard the train leaving half an hour sooner.
 */
export function itineraryRideSignature(
  itin: import('../../types/integration.types').TransitItinerary,
): string {
  return itin.legs
    .filter(l => l.mode !== 'WALK')
    .map(l => {
      const run = l.transitLeg ? `@${l.tripId ?? l.startTime}` : ''
      return `${l.routeId ?? l.mode}${run}:${l.from?.stopId ?? ''}→${l.to?.stopId ?? ''}`
    })
    .join('|')
}

/** Only transit legs at most this long (in-vehicle seconds) are walk-checked. */
export const COLLAPSE_MAX_RIDE_SEC = 360

/** Beyond this straight-line distance a leg is never walkable. */
export const COLLAPSE_MAX_WALK_METERS = 1500

/**
 * Time transit costs beyond the ride itself (waiting, boarding). A transit
 * leg is only worth keeping if it beats walking by more than this — which
 * is why a one-block bus you'd wait 5 min for loses to a 3-min walk.
 */
export const COLLAPSE_OVERHEAD_SEC = 240

/** Estimated street walking speed (m/s) incl. detour factor, for the
 *  collapse decision only — real geometry comes from enrichment later. */
export const WALK_ESTIMATE_MPS = 1.4 / 1.35

/**
 * Replace transit legs that walking beats with a walk, then merge adjacent
 * walks. General rule: a leg survives only if `rideTime + overhead < walkTime`,
 * so a one-block bus you'd wait for loses to a short walk while a fast
 * subway one-stop (far apart) is protected.
 *
 * The walk time is estimated from straight-line distance — cheap (no routing
 * call) and good enough because the overhead margin absorbs the error. The
 * resulting walks carry the MOTIS geometry as a placeholder;
 * enrichIntermodalWalks re-routes and re-times them (a collapsed boundary
 * leg becomes an access/egress walk, a collapsed mid leg a transfer walk —
 * both already handled there).
 */
export function collapseWalkableTransitLegs(segments: TripSegment[]): TripSegment[] {
  const collapsed = segments.map((seg) => {
    if (seg.mode !== 'transit') return seg
    if (seg.duration > COLLAPSE_MAX_RIDE_SEC) return seg
    const crow = metersBetween(
      seg.start.location,
      seg.end.location,
    )
    if (crow > COLLAPSE_MAX_WALK_METERS) return seg

    const walkEst = crow / WALK_ESTIMATE_MPS
    // Keep the transit leg only if it beats walking by the overhead.
    if (walkEst > seg.duration + COLLAPSE_OVERHEAD_SEC) return seg

    // Walk wins — replace with a walk (geometry refined by enrichment).
    return {
      ...seg,
      mode: 'walking' as const,
      vehicle: undefined,
      cost: undefined,
      details: undefined,
      co2: 0,
      distance: crow,
      duration: walkEst,
    } as TripSegment
  })

  // Merge runs of consecutive walking segments into one (start of first →
  // end of last). enrichIntermodalWalks recomputes geometry/timing after.
  const merged: TripSegment[] = []
  for (const seg of collapsed) {
    const prev = merged[merged.length - 1]
    if (seg.mode === 'walking' && prev?.mode === 'walking') {
      prev.end = seg.end
      prev.endTime = seg.endTime
      prev.distance += seg.distance
      prev.duration =
        (new Date(seg.endTime).getTime() - new Date(prev.startTime).getTime()) / 1000
    } else {
      merged.push(seg)
    }
  }
  return merged
}

/**
 * Walk-time budget (seconds) for a MOTIS access/egress leg, derived from the
 * user's maxWalkingDistance (or `defaultSec` when unset), but never below
 * `minSec`. See TRANSIT_ACCESS_WALK_FLOOR_SEC for why transit callers pass a
 * floor; non-transit callers (shared-vehicle dock walks) pass none, since
 * walking 25 min to a rental dock is never sensible.
 *
 * MOTIS spends the budget as walk time along streets, which detour, so a
 * plain meters/speed conversion undershoots the stated distance; 20%
 * headroom and a minute of slack keep it meaning "about this far".
 */
export function walkSecondsBudget(
  maxWalkingDistanceM: number | undefined,
  defaultSec: number,
  minSec = 0,
): number {
  const raw = maxWalkingDistanceM
    ? Math.round((maxWalkingDistanceM / 1.4) * 1.2) + 60
    : defaultSec
  return Math.max(raw, minSec)
}

/**
 * Transit modes that board inside a station (vs curbside/pier).
 * Trams/streetcars are deliberately excluded — they board from curbside
 * or median platforms, and snapping to a nearby building's "entrance"
 * teleports the walk to the wrong facility (e.g. the bus terminal a
 * block from a streetcar stop).
 */
export const STATION_ROUTE_TYPES = new Set([
  'subway', 'rail', 'monorail', 'funicular',
])

/** True when the segment is a transit leg boarding inside a station. */
export function isStationTransit(seg: TripSegment): boolean {
  if (seg.mode !== 'transit') return false
  const type = seg.details?.transitDetails?.route?.type
  return type != null && STATION_ROUTE_TYPES.has(type)
}

/** Which way the train runs at the platform the rider uses. */
export function platformBearing(leg: TripSegment, end: 'board' | 'alight'): number | null {
  const stops = leg.details?.transitDetails?.stops ?? []
  if (stops.length < 2) return null
  const [a, b] = end === 'board' ? [stops[0], stops[1]] : [stops[stops.length - 2], stops[stops.length - 1]]
  return bearingDeg(a.location, b.location)
}

export function legRoutes(leg: TripSegment): string[] {
  const td = leg.details?.transitDetails
  return [td?.route, ...(td?.routeOptions ?? [])]
    .map((r) => r?.shortName)
    .filter((name): name is string => !!name)
}

export function adaptIntermodalLeg(
  leg: import('../../types/integration.types').TransitLeg,
): TripSegment | null {
  if (leg.transitLeg) return buildTransitSegment(leg)

  let geometry: any = null
  if (leg.geometry?.coordinates) {
    geometry = leg.geometry.coordinates.map(
      ([lng, lat]: [number, number]) => ({ lat, lng }),
    )
  }

  const distance = leg.distance > 0
    ? leg.distance
    : pathMeters(geometry)

  // Street-mode legs (WALK, BIKE, CAR, CAR_PARKING, RENTAL)
  const mode = mapIntermodalStreetMode(leg.mode)
  const ownership = leg.mode === 'RENTAL' ? 'shared' as const : undefined

  const segment: TripSegment = {
    segmentIndex: 0,
    mode,
    ownership,
    start: {
      location: { lat: leg.from.lat, lng: leg.from.lng },
      type: 'via',
      label: leg.from.name || undefined,
    },
    end: {
      location: { lat: leg.to.lat, lng: leg.to.lng },
      type: 'via',
      label: leg.to.name || undefined,
    },
    startTime: leg.startTime,
    endTime: leg.endTime,
    duration: leg.duration,
    distance,
    geometry,
    instructions: [],
    co2: distance * (CO2_PER_METER[mode] ?? 0),
  }

  // Add shared mobility details for RENTAL legs
  if (leg.mode === 'RENTAL') {
    const pricing = leg.rentalPricing
    segment.details = {
      sharedMobilityDetails: {
        provider: leg.rentalProvider || 'Unknown',
        stationName: leg.rentalStationName,
        toStationName: (leg as any).rentalToStationName,
        vehicleType: mapRentalFormFactor(leg.rentalFormFactor),
        propulsionType: mapPropulsionType((leg as any).rentalPropulsionType),
        stationId: leg.rentalStationId,
        unlockUri: (leg as any).rentalUri,
        ...(pricing && {
          pricing: {
            currency: pricing.currency,
            unlockPrice: pricing.unlockPrice,
            perMinuteRate: pricing.perMinuteRate,
            estimatedCost: pricing.estimatedCost,
            planName: pricing.planName,
          },
        }),
      },
    }
    // Fold the GBFS fare estimate into trip cost (calculateStats sums these).
    if (pricing && pricing.estimatedCost > 0) {
      segment.cost = { value: pricing.estimatedCost, currency: pricing.currency }
    }
  }

  return segment
}

export function mapPropulsionType(prop?: string): 'human' | 'electric_assist' | 'electric' | undefined {
  switch (prop) {
    case 'HUMAN': return 'human'
    case 'ELECTRIC_ASSIST': return 'electric_assist'
    case 'ELECTRIC': return 'electric'
    default: return undefined
  }
}

export function mapIntermodalStreetMode(motisMode: string): Mode {
  switch (motisMode) {
    case 'WALK': return 'walking'
    case 'BIKE': case 'BICYCLE': return 'biking'
    case 'CAR': case 'CAR_PARKING': case 'CAR_DROPOFF': return 'driving'
    case 'RENTAL': return 'biking'
    default: return 'walking'
  }
}

export function mapRentalFormFactor(formFactor?: string): SharedMobilityDetails['vehicleType'] {
  switch (formFactor) {
    case 'BICYCLE': case 'CARGO_BICYCLE': return 'bike'
    case 'SCOOTER_STANDING': case 'SCOOTER_SEATED': return 'scooter'
    case 'CAR': return 'car'
    case 'MOPED': return 'moped'
    default: return 'bike'
  }
}

/**
 * Build a TripSegment from a MOTIS transit leg.
 * Maps MOTIS OTPAPI fields to our TransitDetails type.
 */
export function buildTransitSegment(leg: any): TripSegment {
  const departureStop: TransitStop = {
    id: leg.from.stopId || '',
    name: leg.from.name || '',
    location: { lat: leg.from.lat, lng: leg.from.lng },
    platformCode: leg.from.platformCode,
    departureTime: leg.startTime,
  }

  const arrivalStop: TransitStop = {
    id: leg.to.stopId || '',
    name: leg.to.name || '',
    location: { lat: leg.to.lat, lng: leg.to.lng },
    platformCode: leg.to.platformCode,
    arrivalTime: leg.endTime,
  }

  const intermediateStops: TransitStop[] = (leg.intermediateStops || []).map(
    (s: any, i: number) => ({
      id: s.stopId || '',
      name: s.name || '',
      location: { lat: s.lat, lng: s.lng },
      platformCode: s.platformCode,
      arrivalTime: s.arrival,
      departureTime: s.departure,
      stopSequence: i + 1,
    }),
  )

  const routeType = routeTypeForMotisMode(leg.mode)
  const headsign = riderHeadsign(leg.headsign, leg.lastStopName, leg.routeLongName)

  const transitDetails: TransitDetails = {
    route: {
      id: leg.routeId || '',
      shortName: leg.routeShortName,
      longName: leg.routeLongName,
      type: routeType,
      color: leg.routeColor,
      textColor: leg.routeTextColor,
      agency: {
        id: leg.agencyId || '',
        name: leg.agencyName || '',
      },
    },
    trip: {
      id: leg.tripId || '',
      headsign: leg.headsign,
    },
    stops: [departureStop, ...intermediateStops, arrivalStop],
    departureStop,
    arrivalStop,
    headsign,
    ...(leg.directionLabel && { directionLabel: leg.directionLabel }),
    ...(leg.entrance && { entrance: leg.entrance }),
    ...(leg.exit && { exit: leg.exit }),
    ...(leg.transfer && { transfer: leg.transfer }),
    ...(leg.boardingPosition && { boardingPosition: leg.boardingPosition }),
    shortName: leg.routeShortName,
    color: leg.routeColor,
    textColor: leg.routeTextColor,
    directionId: leg.directionId,
  }

  // Every line that runs this segment directly (interchangeable routes like
  // the 4/5 or N/Q), from barrelman's GTFS trip patterns — complete even when
  // MOTIS's time-optimal search only surfaced one of them. Applied to every
  // transit leg so an un-merged single trip still advertises its alternates.
  const interchange: any[] = Array.isArray(leg.interchangeableRoutes)
    ? leg.interchangeableRoutes.filter((r: any) => r.shortName)
    : []
  if (interchange.length > 1 && offersRouteOptions(routeType)) {
    transitDetails.routeOptions = interchange
      .map((r) => ({
        id: r.routeId || '',
        shortName: r.shortName,
        longName: r.longName,
        type: routeType,
        color: r.color,
        textColor: r.textColor,
        agency: { id: leg.agencyId || '', name: leg.agencyName || '' },
      }))
      .sort((a, b) =>
        (a.shortName ?? '').localeCompare(b.shortName ?? '', undefined, {
          numeric: true,
        }),
      )
  }

  // Surface realtime metadata from MOTIS legs. Barrelman passes through
  // the GTFS-RT fields: realTime (boolean), departureDelay/arrivalDelay
  // (seconds, positive = late).
  if (leg.realTime) {
    transitDetails.realTimeData = true
    if (leg.departureDelay != null) {
      transitDetails.delay = leg.departureDelay
    }
  }

  // Convert GeoJSON geometry to Array<{lat, lng}> format
  // Barrelman returns {type: 'LineString', coordinates: [[lng,lat],...]}
  // but the frontend map layer expects [{lat, lng}, ...]
  let geometry: any = null
  if (leg.geometry?.coordinates) {
    geometry = leg.geometry.coordinates.map(
      ([lng, lat]: [number, number]) => ({ lat, lng }),
    )
  }

  // MOTIS often returns distance=0 for transit legs — compute from geometry
  const distance = leg.distance > 0
    ? leg.distance
    : pathMeters(geometry)

  return {
    segmentIndex: 0,
    mode: 'transit',
    start: {
      location: { lat: leg.from.lat, lng: leg.from.lng },
      type: 'via',
      label: leg.from.name,
    },
    end: {
      location: { lat: leg.to.lat, lng: leg.to.lng },
      type: 'via',
      label: leg.to.name,
    },
    startTime: leg.startTime,
    endTime: leg.endTime,
    duration: leg.duration,
    distance,
    geometry,
    ...(leg.structures && { structures: leg.structures }),
    instructions: [],
    co2: distance * CO2_PER_METER.transit,
    details: { transitDetails },
  }
}
