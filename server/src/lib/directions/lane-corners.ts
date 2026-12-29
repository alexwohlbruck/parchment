import type { Coordinate, LaneGeometry, RouteLanes } from '../../types/unified-routing.types'
import { laneMeasures, sample } from './lane-approach'

type Point = [number, number]

function pointAt({ coordinates, measures }: LaneGeometry, at: number): Point {
  return sample(coordinates, measures, at)
}

function vector(a: Point, b: Point): Point {
  return [(b[0] - a[0]) * 111320 * Math.cos(a[1] * Math.PI / 180), (b[1] - a[1]) * 111320]
}

function cosine(a: Point, b: Point): number {
  return (a[0] * b[0] + a[1] * b[1]) / (Math.hypot(...a) * Math.hypot(...b) || 1)
}

/**
 * Offsetting both sides of a junction can give one route measure two
 * positions, or leave a short backward link between consecutive corner
 * arcs. Replace only those display joins. Routing, instructions and the
 * distance represented by every unaffected point stay unchanged.
 */
export function repairLaneCorners(
  geometry: Coordinate[], lanes: RouteLanes, line: LaneGeometry, bike = false,
): LaneGeometry {
  const { coordinates: p, measures: m } = line
  if (!lanes.ways?.length || geometry.length < 3 || m.length !== p.length || m.length < 4) return line
  const joins = lanes.ways.flatMap(w => [w.from, w.to])
  const out: LaneGeometry = { coordinates: [], measures: [] }
  let centre: LaneGeometry | undefined
  let next = 0, way = 0
  function copyThrough(end: number) {
    while (next < m.length && m[next] <= end) {
      out.coordinates.push(p[next])
      out.measures.push(m[next++])
    }
  }
  for (let i = 1; i < m.length - 1; i++) {
    const at = m[i]
    while (way < joins.length && joins[way] < at - 5) way++
    if (way === joins.length || joins[way] > at + 5) continue
    const incoming = vector(p[i - 1], p[i])
    const outgoing = vector(p[i], p[i + 1])
    const abrupt = cosine(incoming, outgoing)
    const span = m[i + 1] - at
    const displacement = Math.hypot(...outgoing)
    const jump = span < 0.15 && displacement > 0.25
    // A way boundary exactly on a vertex can fold the same lateral
    // jump into one regular 2.5 m sample instead of duplicating it.
    const stretched = span <= 2.51 && displacement > span + 1
    // An arc advances by at most 10 degrees per vertex. Two opposite
    // deflections over the short link between arcs form a visible notch.
    if (!jump && abrupt > 0.65) continue
    let notch = false
    for (let j = i + 1; j + 1 < m.length && m[j] - at <= (stretched ? 2.51 : 2); j++) {
      const after = vector(p[j], p[j + 1])
      if (cosine(incoming, after) > 0.8 && cosine(outgoing, after) < 0.7) {
        notch = true
        break
      }
    }
    if (!jump && !notch && abrupt > -0.5) continue
    const reach = notch && displacement < 2 ? 3 : bike ? 12 : 8
    const middle = stretched && notch ? m[i + 1] : at
    const start = middle - reach, end = middle + reach
    if (start < m[0] + 2 || end > m[m.length - 1] - 2 || start <= (out.measures.at(-1) ?? 0)) continue

    if (!centre) {
      centre = { coordinates: geometry.map(c => [c.lng, c.lat]), measures: laneMeasures(geometry) }
    }
    if (end > centre.measures[centre.measures.length - 1]) continue
    const pivot = pointAt(centre, middle)
    // Never short-cut a turnback in the underlying itinerary.
    if (cosine(vector(pointAt(centre, start), pivot), vector(pivot, pointAt(centre, end))) < -0.5) continue

    const a = pointAt(line, start), d = pointAt(line, end)
    const before = pointAt(line, start - 2), after = pointAt(line, end + 2)
    const chord = vector(a, d), left = vector(before, a), right = vector(d, after)
    // The handles must progress along the chord, even on a tight turn.
    if (cosine(left, chord) < 0.1 || cosine(right, chord) < 0.1 || cosine(left, right) < -0.55) continue
    const handle = Math.hypot(...chord) * (notch ? 0.23 : cosine(left, right) > 0.9 ? 1 / 3 : 0.4)
    const u = handle / Math.hypot(...left), v = handle / Math.hypot(...right)
    const b = [a[0] + (a[0] - before[0]) * u, a[1] + (a[1] - before[1]) * u]
    const c = [d[0] - (after[0] - d[0]) * v, d[1] - (after[1] - d[1]) * v]
    copyThrough(start)
    for (let k = 0; k <= 16; k++) {
      if (k === 0 && out.measures.at(-1) === start) continue
      const t = k / 16, r = 1 - t
      const axis = (j: number) => r ** 3 * a[j] + 3 * r * r * t * b[j] + 3 * r * t * t * c[j] + t ** 3 * d[j]
      out.coordinates.push([axis(0), axis(1)])
      out.measures.push(start + (end - start) * t)
    }
    while (next < m.length && m[next] <= end) next++
  }
  if (!next) return line
  copyThrough(Infinity)
  return out
}
