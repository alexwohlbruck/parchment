import type {
  Coordinate,
  RouteHazard,
} from '../../../types/unified-routing.types'
import { metersBetween } from '../../geo/distance'
import { HazardSegment, bearing, measure, search } from './hazard-path'

const SHARP_CURVE_DEG = 60

const CURVE_PROBE_METERS = 15

const CURVE_SAMPLE_METERS = 10

const MANEUVER_CLEARANCE_METERS = 30

/**
 * Index of the first sample closest to a point. Samples are at most a step apart, so
 * a sample `gap` away rules out the next (gap - best) / step as any closer.
 */
function nearestSample(samples: Coordinate[], point: Coordinate): number {
  const step = 2 * CURVE_SAMPLE_METERS
  let best = 0
  let bestGap = Infinity
  const consider = (k: number) => {
    const gap = metersBetween(samples[k], point)
    if (gap < bestGap || (gap === bestGap && k < best)) {
      bestGap = gap
      best = k
    }
    return gap
  }
  const stride = Math.ceil(Math.sqrt(samples.length))
  for (let k = 0; k < samples.length; k += stride) consider(k)
  for (let k = 0; k < samples.length; ) {
    const gap = consider(k)
    k += Math.max(1, Math.floor((gap - bestGap) / step))
  }
  return best
}

/** Whether a distance along the segment is close to one of its turn instructions. */
export function maneuverNearness(segment: HazardSegment, path: ReturnType<typeof measure>): (d: number) => boolean {
  const samples: Coordinate[] = []
  for (let d = 0; d <= path.length; d += CURVE_SAMPLE_METERS) samples.push(path.at(d))
  const maneuvers = (segment.instructions ?? [])
    .map((instruction) => nearestSample(samples, instruction.coordinate) * CURVE_SAMPLE_METERS)
    .sort((a, b) => a - b)
  return (d: number) => {
    const next = maneuvers[search(maneuvers, d - MANEUVER_CLEARANCE_METERS, 0, maneuvers.length, true)]
    return next !== undefined && next < d + MANEUVER_CLEARANCE_METERS
  }
}

/** Bends sharp enough to slow for that aren't themselves a turn instruction. */
export function sharpCurves(segment: HazardSegment, path: ReturnType<typeof measure>): RouteHazard[] {
  if (segment.mode === 'walking' || path.length < CURVE_PROBE_METERS * 3) return []
  const nearManeuver = maneuverNearness(segment, path)
  const curves: RouteHazard[] = []
  let lastCurve = -Infinity
  for (let d = CURVE_PROBE_METERS; d <= path.length - CURVE_PROBE_METERS; d += CURVE_SAMPLE_METERS) {
    const before = bearing(path.at(d - CURVE_PROBE_METERS), path.at(d))
    const after = bearing(path.at(d), path.at(d + CURVE_PROBE_METERS))
    const turn = Math.abs(((after - before + 540) % 360) - 180)
    if (turn < SHARP_CURVE_DEG || d - lastCurve < 60) continue
    if (nearManeuver(d)) continue
    lastCurve = d
    curves.push({ kind: 'sharp_curve', severity: turn >= 90 ? 'high' : 'medium', startDistance: d, coordinate: path.at(d), variant: String(Math.round(turn)) })
  }
  return curves
}
