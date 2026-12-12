import { metersBetween } from '../geo/distance'

export const ELEVATION_PROFILE_MAX_SAMPLES = 200
/** Climbs smaller than this are noise in the DEM, not hills. */
const NOISE_METRES = 3

export interface ElevationProfile {
  /** Metres along the trip, from 0 to its length. */
  distances: number[]
  /** Metres above sea level at each distance. */
  elevations: number[]
  ascent: number
  descent: number
}

type Point = { lat: number; lng: number; elevation?: number }
type Segment = { mode?: string; geometry?: Point[]; totalElevationGain?: number; totalElevationLoss?: number }

function climbs(elevations: number[]) {
  let anchor = elevations[0]
  let ascent = 0
  let descent = 0
  for (const e of elevations) {
    const change = e - anchor
    if (Math.abs(change) < NOISE_METRES) continue
    if (change > 0) ascent += change
    else descent -= change
    anchor = e
  }
  return { ascent, descent }
}

/**
 * Up to `maxSamples` evenly spaced heights along a trip's segments, plus its climb.
 * Ascent and descent are the router's own totals where it gives them, as the web's
 * trip detail shows, and otherwise come from the heights. Driving doesn't count.
 */
export function elevationProfile(segments: Segment[], maxSamples = ELEVATION_PROFILE_MAX_SAMPLES): ElevationProfile | undefined {
  const along: number[] = []
  const heights: number[] = []
  let distance = 0
  let previous: Point | undefined
  for (const segment of segments) {
    for (const point of segment.geometry ?? []) {
      if (previous) distance += metersBetween(previous, point)
      previous = point
      if (typeof point.elevation !== 'number') continue
      along.push(distance)
      heights.push(point.elevation)
    }
  }
  if (heights.length < 2 || along[along.length - 1] === 0) return undefined

  const start = along[0]
  const end = along[along.length - 1]
  const count = Math.min(heights.length, maxSamples)
  const distances: number[] = []
  const elevations: number[] = []
  let j = 1
  for (let i = 0; i < count; i++) {
    const d = start + ((end - start) * i) / (count - 1)
    while (j < along.length - 1 && along[j] < d) j++
    const span = along[j] - along[j - 1]
    const f = span > 0 ? Math.min(1, Math.max(0, (d - along[j - 1]) / span)) : 0
    distances.push(Math.round(d))
    elevations.push(Math.round((heights[j - 1] + (heights[j] - heights[j - 1]) * f) * 10) / 10)
  }

  const active = segments.filter(s => s.mode !== 'driving')
  const routed = active.filter(s => typeof s.totalElevationGain === 'number')
  const computed = climbs(heights)
  const ascent = routed.length ? routed.reduce((sum, s) => sum + (s.totalElevationGain ?? 0), 0) : computed.ascent
  const descent = routed.length ? routed.reduce((sum, s) => sum + (s.totalElevationLoss ?? 0), 0) : computed.descent
  return { distances, elevations, ascent: Math.round(ascent), descent: Math.round(descent) }
}

/** A plan with `elevationProfile` beside each trip that has heights. */
export function withElevationProfiles<P extends { trips: { trip: { segments: Segment[] } }[] }>(plan: P): P {
  return {
    ...plan,
    trips: plan.trips.map((entry) => {
      const profile = elevationProfile(entry.trip.segments)
      return profile ? { ...entry, elevationProfile: profile } : entry
    }),
  }
}
