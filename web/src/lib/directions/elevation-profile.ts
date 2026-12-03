import * as turf from '@turf/turf'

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
