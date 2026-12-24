// The planner's scored candidates as the trips the UI shows.
import { shareableWaypointId } from './directions-url'
import { canonicalMode } from './travel-mode'
import type { TransitDetails, TransitRoute, TripCandidate, TripSegment } from '@server/types/trip.types'
import type { Place } from '@/types/place.types'

/** A segment end whose place may be the client's partial copy of a waypoint's place. */
type SegmentEnd = Omit<TripSegment['end'], 'place'> & { place?: Partial<Place> | null }

/**
 * Extract transit-specific fields from a segment's transitDetails.
 * Returns an object with lineName, lineColor, headsign, etc. —
 * or empty object if not a transit segment.
 */
function extractTransitFields(seg: TripSegment): Partial<ReturnType<typeof transitFields>> {
  const td = seg.details?.transitDetails
  return td ? transitFields(td) : {}
}

function transitFields(td: TransitDetails) {
  return {
    lineName: td.shortName || td.route?.shortName || td.route?.longName,
    lineColor: td.color || td.route?.color,
    lineTextColor: td.textColor || td.route?.textColor,
    lineLongName: td.route?.longName,
    headsign: td.headsign || td.trip?.headsign,
    directionLabel: td.directionLabel,
    transfer: td.transfer,
    boardingPosition: td.boardingPosition,
    entrance: td.entrance,
    exit: td.exit,
    tripShortName: td.trip?.shortName,
    // Interchangeable routes on shared track (e.g. the 4 and the 5). Present
    // (length > 1) on merged legs — render "4 or 5" and union the board.
    routeOptions: (td.routeOptions ?? []).map((r: TransitRoute) => ({
      id: r.id,
      shortName: r.shortName,
      color: r.color,
      textColor: r.textColor,
    })),
    directionId: td.directionId,
    agencyName: td.route?.agency?.name,
    agencyId: td.route?.agency?.id,
    routeType: td.route?.type,
    tripId: td.trip?.id,
    departureStop: td.departureStop,
    arrivalStop: td.arrivalStop,
    intermediateStops: td.stops?.slice(1, -1), // exclude first/last
    realTimeData: td.realTimeData,
    delay: td.delay,
    transitDetails: td,
  }
}

/**
 * Map a single raw backend segment to the flattened UI format.
 */
function mapSegment(seg: TripSegment, id: string, legIndex: number) {
  const end: SegmentEnd = seg.end
  return {
    id,
    type: 'route',
    legIndex,
    mode: canonicalMode(seg.mode),
    vehicleType: seg.vehicle?.type || seg.mode,
    vehicle: seg.vehicle ?? null,
    startTime: new Date(seg.startTime),
    endTime: new Date(seg.endTime),
    duration: seg.duration,
    distance: seg.distance,
    waitSeconds: seg.waitSeconds,
    geometry: seg.geometry,
    instructions: seg.instructions,
    totalElevationGain: seg.totalElevationGain,
    totalElevationLoss: seg.totalElevationLoss,
    maxElevation: seg.maxElevation,
    minElevation: seg.minElevation,
    edgeSegments: seg.edgeSegments,
    structures: seg.structures,
    drivingSide: seg.drivingSide,
    laneGeometry: seg.laneGeometry,
    lanePlan: seg.lanePlan,
    hazards: seg.hazards ?? [],
    start: seg.start,
    end,
    ownership: seg.ownership ?? 'personal',
    carryingVehicle: seg.carryingVehicle ?? false,
    sharedMobilityDetails: seg.details?.sharedMobilityDetails ?? null,
    stationEntrance: seg.stationEntrance ?? null,
    ...extractTransitFields(seg),
  }
}

/** One leg part as the trip UI reads it: the planner's segment with its transit details lifted to the top. */
export type TripSegmentView = ReturnType<typeof mapSegment>

/** A planned trip as the trip UI reads it. */
export type TripView = ReturnType<typeof mapCandidate>

/** Map one scored backend candidate to the flattened UI trip; `places` holds each waypoint's place, by index. */
export function mapCandidate(candidate: TripCandidate, idx: number, places: WaypointPlace[] = []) {
  const stats = candidate.trip.tripStats
  return {
    id: `${candidate.trip.requestId || `trip-${Date.now()}`}-${idx}`,
    mode: canonicalMode(candidate.trip.segments[0]?.mode || 'walking'),
    vehicleType: candidate.trip.segments[0]?.vehicle?.type || 'walking',
    summary: {
      totalDuration: stats.totalDuration,
      totalDistance: stats.totalDistance,
      hasTolls: false,
      hasHighways: false,
      hasFerries: false,
    },
    segments: withLegEndPlaces(flattenSegments(candidate.trip.segments), places),
    startTime: new Date(candidate.trip.earliestStartTime),
    endTime: new Date(candidate.trip.latestEndTime),
    isRecommended: candidate.rank === 1,
    rank: candidate.rank,
    provider: 'multimodal',
    cost: stats.totalCost
      ? { total: { amount: stats.totalCost.value, currency: stats.totalCost.currency } }
      : undefined,
    co2Emissions: stats.totalCo2 ?? undefined,
    departureProfile: candidate.trip.departureProfile,
    vehicleInHand: candidate.trip.vehicleInHand,
  }
}

type WaypointPlace = Partial<Place> | null | undefined

/** Gives each leg's last segment the place of the waypoint it ends at, which the planner only knows by coordinates. */
function withLegEndPlaces(segments: TripSegmentView[], places: WaypointPlace[]): TripSegmentView[] {
  return segments.map((seg, i) => {
    const place = places[seg.legIndex + 1]
    const lastOfLeg = segments[i + 1]?.legIndex !== seg.legIndex
    if (!place || !shareableWaypointId(place) || !lastOfLeg || seg.end?.place) return seg
    return { ...seg, end: { ...seg.end, place } }
  })
}

/**
 * Flatten multimodal segments into single array.
 * Transit segments get extra fields (lineName, lineColor, stops, etc.).
 */
function flattenSegments(segments: TripSegment[]): TripSegmentView[] {
  return segments.flatMap(segment => {
    if (segment.details?.multimodalSegments) {
      return segment.details.multimodalSegments.map(
        (seg, i) =>
          mapSegment(
            seg,
            `segment-${segment.segmentIndex}-${i}`,
            seg.legIndex ?? segment.legIndex ?? 0,
          ),
      )
    }

    return [
      mapSegment(
        segment,
        `segment-${segment.segmentIndex}`,
        segment.legIndex ?? 0,
      ),
    ]
  })
}
