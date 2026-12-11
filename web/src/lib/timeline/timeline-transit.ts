import type {
  LocationHistorySegment,
  LocationHistoryTransitLeg,
} from '@server/types/location-history.types'

export interface RideSummary {
  legs: LocationHistoryTransitLeg[]
  lines: string
  from: string
  to: string
}

/** What a matched transit trip rode, first boarding to last alighting; null without legs. */
export function rideSummary(segment: LocationHistorySegment): RideSummary | null {
  const legs = segment.transitLegs ?? []
  if (legs.length === 0) return null
  return {
    legs,
    lines: legs.map((leg) => leg.line.name).join(', '),
    from: legs[0].from.name,
    to: legs[legs.length - 1].to.name,
  }
}

/** One line feature per leg ridden, in the line's colour or `fallback`. */
export function transitLegFeatures(segments: LocationHistorySegment[], fallback: string) {
  return segments.flatMap((segment) =>
    (segment.transitLegs ?? [])
      .filter((leg) => leg.geometry.length >= 2)
      .map((leg) => ({
        type: 'Feature' as const,
        properties: { color: leg.line.color ? `#${leg.line.color}` : fallback },
        geometry: {
          type: 'LineString' as const,
          coordinates: leg.geometry.map((c) => [c.lng, c.lat]),
        },
      })),
  )
}
