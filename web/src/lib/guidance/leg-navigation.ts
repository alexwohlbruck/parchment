import type { TransitRouteType } from '@/types/trip.types'
import type { TripOption } from '@/types/directions.types'
import { type NavRoute, type NavSegmentInput } from '@/lib/guidance/nav-route'
import type { LanePlan } from '@/lib/guidance/lanes'
import { type TransitSegmentInput } from '@/lib/guidance/transit-progress'
import { type GuidedSegment } from '@/lib/transit/station/station-walks'

export function isLegNavigable(trip: TripOption, legIndex: number): boolean {
  const leg = trip.segments.filter(s => (s.legIndex ?? 0) === legIndex)
  const hasShape = leg.some(s => (s.geometry?.length ?? 0) > 1)
  return hasShape && leg.every((s, index) =>
    (s.geometry?.length ?? 0) > 1 || (
      s.mode === 'walking' && s.distance === 0 &&
      leg[index - 1]?.mode === 'transit' && leg[index + 1]?.mode === 'transit'
    ),
  )
}

export function nextNavigableLeg(trip: TripOption, after: number): number | null {
  const legs = new Set(trip.segments.map(s => s.legIndex ?? 0))
  for (const leg of [...legs].sort((a, b) => a - b)) {
    if (leg > after && isLegNavigable(trip, leg)) return leg
  }
  return null
}

export type LegSegment = NavSegmentInput & TransitSegmentInput & GuidedSegment & {
  legIndex?: number
  tripId?: string
  routeType?: number | TransitRouteType
  lineTextColor?: string
  lineLongName?: string
  delay?: number
  duration?: number
  ownership?: string
  end?: { label?: string; location?: { lat: number; lng: number }; place?: { id?: string } | null }
  sharedMobilityDetails?: { stationName?: string; toStationName?: string; availableDocks?: number } | null
}

export function legSegments(trip: TripOption, legIndex: number): LegSegment[] {
  return trip.segments.filter(
    s => (s.legIndex ?? 0) === legIndex && (s.geometry?.length ?? 0) > 1,
  )
}

/** The lane plans the route came with, by step. */
export function routeLanePlans(route: NavRoute): Map<number, LanePlan> {
  return new Map(route.steps.flatMap(step => (step.lanePlan ? [[step.index, step.lanePlan] as const] : [])))
}
