import type { RouteHazard } from '../../../types/unified-routing.types'
import { HazardSegment, measure, search } from './hazard-path'

/** Grades are for people under their own power; a car's climb isn't a hazard. */
const STEEP_GRADE: Record<string, number> = { walking: 10, cycling: 7 }

/** Elevation models are surface models: buildings make city blocks look like cliffs over short runs. */
const GRADE_WINDOW_METERS = 200

const GRADE_SAMPLE_METERS = 25

/**
 * Sustained grades from the route's elevation profile, smoothed and judged over
 * windows long enough that surface-model noise averages out.
 */
export function steepGrades(segment: HazardSegment, path: ReturnType<typeof measure>): RouteHazard[] {
  const geometry = segment.geometry ?? []
  const threshold = STEEP_GRADE[segment.mode]
  if (!threshold || path.length < GRADE_WINDOW_METERS * 2) return []
  // An elevation of exactly 0 is the model's "no data" (tunnels, gaps), not sea level.
  const known = (i: number) => geometry[i]?.elevation != null && geometry[i].elevation !== 0
  const unknownBefore = [0]
  for (let i = 0; i < geometry.length; i++) unknownBefore.push(unknownBefore[i] + (known(i) ? 0 : 1))
  const coveredBetween = (from: number, to: number) => {
    const first = search(path.cumulative, from, 0, geometry.length)
    const end = search(path.cumulative, to, first, geometry.length, true)
    return unknownBefore[end] === unknownBefore[first]
  }
  /** Smoothing windows overlap on the sample grid, so each grid point is read many times. */
  const elevations = new Map<number, number>()
  const elevationAt = (d: number) => {
    const cached = elevations.get(d)
    if (cached !== undefined) return cached
    const i = path.spanAt(d)
    const span = path.cumulative[i] - path.cumulative[i - 1] || 1
    const t = Math.min(1, Math.max(0, (d - path.cumulative[i - 1]) / span))
    const elevation = geometry[i - 1].elevation! + (geometry[i].elevation! - geometry[i - 1].elevation!) * t
    elevations.set(d, elevation)
    return elevation
  }
  const smoothed = (d: number) => {
    let total = 0
    let n = 0
    for (let x = d - GRADE_WINDOW_METERS / 2; x <= d + GRADE_WINDOW_METERS / 2; x += GRADE_SAMPLE_METERS) {
      total += elevationAt(Math.min(path.length, Math.max(0, x)))
      n++
    }
    return total / n
  }

  const grades: RouteHazard[] = []
  let open: RouteHazard | null = null
  for (let d = 0; d + GRADE_WINDOW_METERS <= path.length; d += GRADE_SAMPLE_METERS) {
    if (!coveredBetween(d - GRADE_WINDOW_METERS / 2, d + GRADE_WINDOW_METERS * 1.5)) {
      open = null
      continue
    }
    const grade = ((smoothed(d + GRADE_WINDOW_METERS) - smoothed(d)) / GRADE_WINDOW_METERS) * 100
    if (Math.abs(grade) >= threshold) {
      if (open && Math.sign(Number(open.variant)) === Math.sign(grade)) {
        open.endDistance = d + GRADE_WINDOW_METERS
        if (Math.abs(grade) > Math.abs(Number(open.variant))) open.variant = String(Math.round(grade))
      } else {
        open = { kind: 'steep_grade', severity: 'medium', startDistance: d, endDistance: d + GRADE_WINDOW_METERS, coordinate: path.at(d), variant: String(Math.round(grade)) }
        grades.push(open)
      }
      if (Math.abs(grade) >= threshold * 1.5) open.severity = 'high'
    } else {
      open = null
    }
  }
  return grades
}
