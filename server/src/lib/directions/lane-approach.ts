import type { Coordinate, LaneGeometry, RouteLanes } from '../../types/unified-routing.types'
import { metersBetween } from '../geo/distance'

type Point = LaneGeometry['coordinates'][number]

/** First sample at or after s. */
function lowerBound(distances: number[], s: number): number {
  let lo = 0, hi = distances.length
  while (lo < hi) {
    const mid = (lo + hi) >>> 1
    if (distances[mid] < s) lo = mid + 1
    else hi = mid
  }
  return lo
}

/** The distance precision used by /route/lanes, which uses a 6371 km earth. */
export function laneMeasures(geometry: Coordinate[]): number[] {
  const along = [0]
  for (let i = 1; i < geometry.length; i++) {
    along.push(along[i - 1] + metersBetween(geometry[i - 1], geometry[i]) * (6371000 / 6371008.8))
  }
  return along
}

/** Edge distances are rounded to decimetres. A second vertex a few centimetres
 * away from a real corner can put the two offsets on opposite sides of it. */
export function snapWayBoundary(along: number[], s: number): number {
  const i = lowerBound(along, s)
  const nearest = i === along.length || (i && s - along[i - 1] < along[i] - s) ? along[i - 1] : along[i]
  return Math.abs(nearest - s) <= 0.051 ? nearest : s
}

export function sample(points: Point[], along: number[], s: number): Point {
  const i = lowerBound(along, s)
  if (!i) return points[0]
  if (i >= points.length) return points[points.length - 1]
  const t = (s - along[i - 1]) / (along[i] - along[i - 1])
  const a = points[i - 1], b = points[i]
  return [a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])]
}

/**
 * Turn arrows often begin partway down a pocket. Barrelman starts changing
 * lanes only there, even if the same lanes are already available upstream.
 * Start on the preceding way when both layouts agree. The recommendation is
 * indexed among motor lanes, while way indices also count cycle lanes.
 */
export function centerApproaches(geometry: Coordinate[], lanes: RouteLanes, line: LaneGeometry): LaneGeometry {
  const ways = lanes.ways
  if (!ways?.length || !lanes.lanePlan.length || geometry.length < 2) return line
  const plans = new Map(lanes.lanePlan.map(p => [p.distance, p]))
  const along = laneMeasures(geometry)
  const center = geometry.map<Point>(p => [p.lng, p.lat])
  const result: LaneGeometry = { coordinates: [], measures: [] }
  let cursor = 0
  function appendUntil(s: number) {
    while (cursor < line.measures.length && line.measures[cursor] < s) {
      result.coordinates.push(line.coordinates[cursor])
      result.measures.push(line.measures[cursor++])
    }
  }

  for (let i = 1; i < ways.length; i++) {
    const way = ways[i], prior = ways[i - 1]
    const plan = plans.get(way.to)
    if (!plan || plans.has(prior.to) || way.entryLane === way.exitLane || Math.abs(prior.to - way.from) > 0.05) continue
    const motor = way.lanes.filter(l => !l.bike), before = prior.lanes.filter(l => !l.bike)
    const index = plan.lanes.findIndex(l => l.valid && l.recommended)
    const target = motor[index], source = motor.find(l => l.index === way.entryLane)
    if (!target || !source || target.index !== way.exitLane || target.bus || source.bus || target.width < 2) continue
    if (motor.length !== before.length || motor.length !== plan.lanes.length ||
        motor.some((l, k) => Math.abs(l.offset - before[k].offset) > 0.25 || l.bus !== before[k].bus)) continue
    if (before[index].turns.length && !before[index].turns.some(t => target.turns.includes(t))) continue
    if (prior.exitLane !== before[motor.indexOf(source)].index || prior.entryLane !== prior.exitLane) continue

    // Keep the existing approach on long ways and leave room for the turn
    // arc and any previous junction. Never draw through a newly opened bay.
    const length = way.to - way.from
    const change = 35 * Math.abs(target.offset - source.offset) / target.width
    if (length >= 35 + change || length < 18) continue
    const settle = Math.max(way.from, way.to - 35)
    const start = Math.max(prior.from + 8, settle - change)
    if (settle - start < 15 || start < (result.measures.at(-1) ?? 0)) continue

    function targetAt(s: number): Point | null {
      const p = sample(center, along, s)
      const a = sample(center, along, s - 1), b = sample(center, along, s + 1)
      const east = 111320 * Math.cos(p[1] * Math.PI / 180)
      const x = (b[0] - a[0]) * east, y = (b[1] - a[1]) * 111320
      const norm = Math.hypot(x, y)
      if (norm < 1.8 || east < 1) return null
      return [p[0] + target.offset * y / norm / east, p[1] - target.offset * x / norm / 111320]
    }
    // Rejoin as soon as the original line has settled on the target lane.
    // No edits in the turning arc itself.
    let end = lowerBound(line.measures, settle)
    for (; end < line.measures.length && line.measures[end] <= way.to - 8; end++) {
      const ideal = targetAt(line.measures[end])
      const p = line.coordinates[end]
      if (ideal && Math.hypot(ideal[0] - p[0], ideal[1] - p[1]) * 111320 < 0.12) break
    }
    if (end >= line.measures.length || line.measures[end] > way.to - 8) continue
    const replacement: Point[] = []
    const measures: number[] = []
    for (let s = start; s < line.measures[end] - 0.1; s += 2) {
      const ideal = targetAt(s)
      if (!ideal) break
      const p = sample(line.coordinates, line.measures, s)
      const t = Math.min(1, (s - start) / (settle - start))
      const mix = t * t * (3 - 2 * t)
      replacement.push([p[0] + mix * (ideal[0] - p[0]), p[1] + mix * (ideal[1] - p[1])])
      measures.push(s)
    }
    if (!measures.length || measures.at(-1)! < line.measures[end] - 2.1) continue
    appendUntil(start - 0.05)
    result.coordinates.push(...replacement)
    result.measures.push(...measures)
    cursor = end
  }
  if (!cursor) return line
  appendUntil(Infinity)
  return result
}
