import type {
  Coordinate,
  RouteEdgeSegment,
  RouteInstruction,
} from '../../../types/unified-routing.types'
import { metersBetween } from '../../geo/distance'

export interface HazardSegment {
  mode: string
  geometry?: Coordinate[] | null
  edgeSegments?: RouteEdgeSegment[]
  instructions?: RouteInstruction[]
}

export function bearing(a: Coordinate, b: Coordinate): number {
  const toRad = Math.PI / 180
  const y = Math.sin((b.lng - a.lng) * toRad) * Math.cos(b.lat * toRad)
  const x =
    Math.cos(a.lat * toRad) * Math.sin(b.lat * toRad) -
    Math.sin(a.lat * toRad) * Math.cos(b.lat * toRad) * Math.cos((b.lng - a.lng) * toRad)
  return (Math.atan2(y, x) * 180) / Math.PI
}

/** First index in [lo, hi) whose value is >= target (or > target when `after`), else hi. */
export function search(values: number[], target: number, lo: number, hi: number, after = false): number {
  while (lo < hi) {
    const mid = (lo + hi) >> 1
    if (after ? values[mid] <= target : values[mid] < target) lo = mid + 1
    else hi = mid
  }
  return lo
}

/** A polyline with lookups by distance along it. */
export function measure(geometry: Coordinate[]) {
  const cumulative = [0]
  for (let i = 1; i < geometry.length; i++) cumulative.push(cumulative[i - 1] + metersBetween(geometry[i - 1], geometry[i]))
  const length = cumulative[cumulative.length - 1] ?? 0
  /** End index of the span holding distance d. */
  const spanAt = (d: number) => search(cumulative, d, 1, Math.max(1, cumulative.length - 1))
  const at = (d: number): Coordinate => {
    if (geometry.length === 0) return { lat: 0, lng: 0 }
    const target = Math.min(Math.max(0, d), length)
    const i = spanAt(target)
    const span = cumulative[i] - cumulative[i - 1] || 1
    const t = Math.min(1, Math.max(0, (target - cumulative[i - 1]) / span))
    const a = geometry[i - 1]
    const b = geometry[i] ?? a
    return { lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t }
  }
  return { length, at, spanAt, cumulative }
}
