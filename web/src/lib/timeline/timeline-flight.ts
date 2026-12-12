import type {
  LocationHistoryFlightEnd,
  LocationHistorySegment,
} from '@server/types/location-history.types'

export interface FlightSummary {
  from: string
  to: string
}

const endLabel = (end: LocationHistoryFlightEnd | null) => end?.code || end?.name || null

/** "LGA → CLT", or the cities without airports; null unless both ends are known. */
export function flightSummary(segment: LocationHistorySegment): FlightSummary | null {
  const from = endLabel(segment.flight?.from ?? null)
  const to = endLabel(segment.flight?.to ?? null)
  return from && to ? { from, to } : null
}
