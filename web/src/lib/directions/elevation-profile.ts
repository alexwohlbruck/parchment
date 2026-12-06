import * as turf from '@turf/turf'
import type { RouteEdgeSegment } from '@/types/directions.types'
import type { RouteProfileType } from './route-profile-colors'

export interface ChartDataPoint {
  distance: number
  elevation: number
}

/** An SVG line and the area under it, in one colour. */
export interface ColoredPath {
  d: string
  fillD: string
  color: string
}

function calculateDistance(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const from = turf.point([lng1, lat1])
  const to = turf.point([lng2, lat2])
  return turf.distance(from, to, { units: 'meters' })
}

/** Elevation against metres travelled, for the points that carry one. */
export function elevationProfile(
  geometry: Array<{ lat: number; lng: number; elevation?: number }> | undefined,
): ChartDataPoint[] {
  if (!geometry || geometry.length === 0) return []

  let cumulativeDistance = 0
  const data: ChartDataPoint[] = []

  for (let i = 0; i < geometry.length; i++) {
    const point = geometry[i]
    if (i > 0) {
      const prev = geometry[i - 1]
      cumulativeDistance += calculateDistance(prev.lat, prev.lng, point.lat, point.lng)
    }
    if (point.elevation !== undefined) {
      data.push({ distance: cumulativeDistance, elevation: point.elevation })
    }
  }
  return data
}

/** The chart's vertical range: the profile's own, padded so the line clears the edges. */
export function elevationDomain(data: ChartDataPoint[]): number[] {
  if (data.length === 0) return [0, 100]
  const elevations = data.map(d => d.elevation).filter((e): e is number => e !== undefined)
  if (elevations.length === 0) return [0, 100]
  let min = Infinity
  let max = -Infinity
  for (const e of elevations) {
    if (e < min) min = e
    if (e > max) max = e
  }
  const range = max - min || 20
  return [min - range * 0.12, max + range * 0.12]
}

/** Index of the edge covering `distance`, or -1. Edges are sorted and half-open. */
export function findEdgeIndex(
  segs: ReadonlyArray<{ startDistance: number; endDistance: number }> | undefined,
  distance: number,
): number {
  if (!segs || segs.length === 0) return -1
  let lo = 0, hi = segs.length - 1
  while (lo <= hi) {
    const mid = (lo + hi) >> 1
    if (distance < segs[mid].startDistance) hi = mid - 1
    else if (distance >= segs[mid].endDistance) lo = mid + 1
    else return mid
  }
  return -1
}

interface PathScales {
  x: (distance: number) => number
  y: (elevation: number) => number
  height: number
  /** Colour of the edge at this index; -1 is a stretch no edge covers. */
  colorOf: (edgeIndex: number) => string
}

/**
 * The profile as SVG paths, one per run of points on the same edge, each
 * starting on the previous run's last point so the line has no gaps.
 */
export function coloredProfilePaths(
  data: ChartDataPoint[],
  edgeSegments: ReadonlyArray<{ startDistance: number; endDistance: number }> | undefined,
  { x: xScale, y: yScale, height, colorOf }: PathScales,
): ColoredPath[] {
  if (data.length < 2) return []

  // No edge data → single primary-color path
  if (!edgeSegments || edgeSegments.length === 0) {
    const lineParts = data.map((p, i) =>
      `${i === 0 ? 'M' : 'L'}${xScale(p.distance).toFixed(1)},${yScale(p.elevation).toFixed(1)}`,
    ).join(' ')
    const firstX = xScale(data[0].distance).toFixed(1)
    const lastX = xScale(data[data.length - 1].distance).toFixed(1)
    return [{
      d: lineParts,
      fillD: `${lineParts} L${lastX},${height} L${firstX},${height} Z`,
      color: colorOf(-1),
    }]
  }

  // Group consecutive points by their edge segment index
  interface PointGroup { edgeIdx: number; points: ChartDataPoint[] }
  const groups: PointGroup[] = []

  for (const point of data) {
    const edgeIdx = findEdgeIndex(edgeSegments, point.distance)
    const last = groups[groups.length - 1]

    if (last && last.edgeIdx === edgeIdx) {
      last.points.push(point)
    } else {
      // Overlap last point of previous group for line continuity
      const overlap = last?.points.length ? [last.points[last.points.length - 1]] : []
      groups.push({ edgeIdx, points: [...overlap, point] })
    }
  }

  return groups.filter(g => g.points.length >= 2).map(g => {
    const color = colorOf(g.edgeIdx)
    const pts = g.points
    const lineParts = pts.map((p, i) =>
      `${i === 0 ? 'M' : 'L'}${xScale(p.distance).toFixed(1)},${yScale(p.elevation).toFixed(1)}`,
    ).join(' ')
    const firstX = xScale(pts[0].distance).toFixed(1)
    const lastX = xScale(pts[pts.length - 1].distance).toFixed(1)
    return {
      d: lineParts,
      fillD: `${lineParts} L${lastX},${height} L${firstX},${height} Z`,
      color,
    }
  })
}

/** Elevation at `distance`, interpolated between the profile's points. */
function elevationAt(data: ChartDataPoint[], distance: number, from: number): { elevation: number; index: number } {
  let i = from
  while (i < data.length - 2 && data[i + 1].distance < distance) i++
  const a = data[i]
  const b = data[i + 1] ?? a
  const span = b.distance - a.distance
  const t = span > 0 ? Math.min(1, Math.max(0, (distance - a.distance) / span)) : 0
  return { elevation: a.elevation + (b.elevation - a.elevation) * t, index: i }
}

/** The profile resampled every `step` metres and averaged over `window` metres, which irons out integer-metre steps in the source. */
export function smoothedProfile(data: ChartDataPoint[], step: number, window: number): ChartDataPoint[] {
  if (data.length < 2) return data
  const total = data[data.length - 1].distance
  const samples: ChartDataPoint[] = []
  let index = 0
  for (let distance = data[0].distance; distance <= total; distance += step) {
    const at = elevationAt(data, distance, index)
    index = at.index
    samples.push({ distance, elevation: at.elevation })
  }
  if (samples[samples.length - 1].distance < total) samples.push({ distance: total, elevation: data[data.length - 1].elevation })

  const half = Math.max(0, Math.round(window / step / 2))
  if (half === 0) return samples
  return samples.map((sample, i) => {
    const lo = Math.max(0, i - half)
    const hi = Math.min(samples.length - 1, i + half)
    let sum = 0
    for (let j = lo; j <= hi; j++) sum += samples[j].elevation
    return { distance: sample.distance, elevation: sum / (hi - lo + 1) }
  })
}

/** A run of the route at one grade, in percent, positive uphill. */
export interface GradeStretch {
  startDistance: number
  endDistance: number
  grade: number
}

const GRADE_STEP = 10
/** Metres of road each elevation is averaged over, so climbs, the steepest grade and the colours agree. */
export const GRADE_SMOOTHING = 150

/** The profile cut into runs of at least `length` metres, each with its grade. */
export function gradeStretches(data: ChartDataPoint[], length?: number): GradeStretch[] {
  if (data.length < 2) return []
  const total = data[data.length - 1].distance - data[0].distance
  const run = length ?? Math.max(100, total / 150)
  const samples = smoothedProfile(data, GRADE_STEP, GRADE_SMOOTHING)
  const every = Math.max(1, Math.round(run / GRADE_STEP))
  const stretches: GradeStretch[] = []
  for (let i = 0; i < samples.length - 1; i += every) {
    const a = samples[i]
    const b = samples[Math.min(i + every, samples.length - 1)]
    const span = b.distance - a.distance
    if (span <= 0) continue
    stretches.push({ startDistance: a.distance, endDistance: b.distance, grade: ((b.elevation - a.elevation) / span) * 100 })
  }
  return stretches
}

/** The steepest climb over any 100 m, in percent, or 0 on a route with none. */
export function maxGrade(data: ChartDataPoint[]): number {
  return slidingGrades(data, 100).reduce((max, grade) => Math.max(max, grade), 0)
}

function slidingGrades(data: ChartDataPoint[], window: number): number[] {
  if (data.length < 2 || data[data.length - 1].distance - data[0].distance < window) return []
  const samples = smoothedProfile(data, GRADE_STEP, GRADE_SMOOTHING)
  const every = Math.round(window / GRADE_STEP)
  const grades: number[] = []
  for (let i = 0; i + every < samples.length; i++) {
    grades.push(((samples[i + every].elevation - samples[i].elevation) / (samples[i + every].distance - samples[i].distance)) * 100)
  }
  return grades
}

/** The lowest and highest points of a profile. */
export function elevationRange(data: ChartDataPoint[]): { min: number; max: number } | null {
  if (data.length === 0) return null
  let min = Infinity
  let max = -Infinity
  for (const { elevation } of data) {
    if (elevation < min) min = elevation
    if (elevation > max) max = elevation
  }
  return { min, max }
}

/** The stretches a profile is coloured by. Incline reads the elevation itself, which is steadier than the engine's per-edge slope. */
export function edgesForProfile(
  profile: RouteProfileType,
  edges: readonly RouteEdgeSegment[] | undefined,
  data: ChartDataPoint[],
): RouteEdgeSegment[] {
  if (profile === 'incline' && data.length > 1) {
    return gradeStretches(data).map(({ startDistance, endDistance, grade }) => ({ startDistance, endDistance, averageSlope: grade }))
  }
  return edges ? [...edges] : []
}
