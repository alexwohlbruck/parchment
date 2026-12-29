import type { LaneGeometry, RouteLaneWay, RouteLanes, RouteLanesRequest } from '../../types/unified-routing.types'
import { sample } from './lane-approach'

/** On two-way streets the HD renderer locates the directional divider on
 * the way. The regular map locates the whole carriageway's centre there. */
function motorLanes(way: RouteLaneWay, side: number) {
  const motor = way.lanes.filter(l => !l.bike)
  if (side < 0) motor.reverse()
  return motor
}

function candidate(way: RouteLaneWay, side: number) {
  const motor = motorLanes(way, side)
  const inner = motor[0]
  if (!inner || inner.width < 2.4 || inner.width > 4.5 || way.to - way.from < 8) return false
  // Centred one-ways, symmetric streets and off-centre placements don't
  // require another lookup. Only a whole number of extra lanes qualifies.
  const halfWidths = 2 * inner.offset * side / inner.width
  return Math.abs(halfWidths - Math.round(halfWidths)) < 0.02 && Math.abs(halfWidths - 1) > 0.1 &&
    Math.abs(halfWidths - 1) <= 3 && halfWidths + motor.length - 1 > 0.9
}

/** Ask only about asymmetric ways. The bike profile honours the actual way
 * direction, so a one-way cannot manufacture a motor lane on the other side.
 * No second routing search is involved. */
export function oppositeRequest(request: RouteLanesRequest, lanes: RouteLanes): RouteLanesRequest | null {
  const length = lanes.laneGeometry?.measures.at(-1)
  if (!length || !lanes.ways?.length || request.coordinates.length > 3000) return null
  const side = lanes.drivingSide === 'right' ? 1 : -1
  const ways = lanes.ways.filter(w => candidate(w, side)).reverse()
  if (!ways.length || ways.length > 250) return null
  return {
    ...request, profile: 'bike', maneuvers: [], coordinates: request.coordinates.slice().reverse(),
    ways: ways.map(w => ({ osmWayId: w.osmWayId, from: Math.max(0, length - w.to), to: length - w.from })),
  }
}

function dividerShift(way: RouteLaneWay, reverse: RouteLaneWay, side: number) {
  const own = motorLanes(way, side), other = motorLanes(reverse, side)
  const a = own[0], b = other[0]
  if (!a || !b || own.length === other.length || Math.abs(a.width - b.width) > 0.05) return 0
  // The two inner lanes must touch at the divider, and the entire measured
  // displacement must be explained by the difference in lane counts. Leave
  // explicit placements, parking asymmetry and continuous turn lanes alone.
  if (Math.abs((a.offset + b.offset) * side - a.width) > 0.05) return 0
  const shift = (b.offset - a.offset) / 2
  return Math.abs(shift - (own.length - other.length) * side * a.width / 2) < 0.05 ? shift : 0
}

/** Draw the same measured path in the divider coordinate system. Taper
 * across way changes on both sides of the join, preserving the turn arc
 * and all original progress measures. */
export function withDividerLine(line: LaneGeometry, lanes: RouteLanes, reverse: RouteLanes): LaneGeometry {
  if (!lanes.ways || !reverse.ways || lanes.drivingSide !== reverse.drivingSide) return line
  const side = lanes.drivingSide === 'right' ? 1 : -1
  const opposing = new Map(reverse.ways.map(w => [w.osmWayId + ':' + w.direction, w]))
  const runs = lanes.ways.flatMap(w => {
    const opposite = opposing.get(w.osmWayId + ':' + (w.direction === 'forward' ? 'backward' : 'forward'))
    const shift = opposite && candidate(w, side) ? dividerShift(w, opposite, side) : 0
    return shift ? [{ from: w.from, to: w.to, shift }] : []
  })
  if (!runs.length) return line
  const end = line.measures.at(-1)!
  // Extra samples keep a taper local even along a long straight with no
  // intermediate vertices. Both variants retain the same measure schedule.
  const distances = new Set(line.measures)
  const reach = 10
  for (const { from, to } of runs) {
    for (const at of [from, to]) {
      if (at <= 0 || at >= end) continue
      for (let s = at - reach; s <= at + reach; s += 2) if (s > 0 && s < end) distances.add(s)
    }
  }
  // The same knot can be reached by subtraction on either side of a join.
  // Sub-millimetre intervals become duplicate positions after projection.
  const measures: number[] = []
  for (const s of [...distances].sort((a, b) => a - b)) {
    if (measures.length && s - measures[measures.length - 1] < 0.001) {
      if (s === end) measures[measures.length - 1] = end
    } else measures.push(s)
  }
  const coordinates = measures.map(s => sample(line.coordinates, line.measures, s))
  const ease = (d: number) => {
    const t = Math.min(1, Math.max(0, (d + reach) / (2 * reach)))
    return t * t * (3 - 2 * t)
  }
  let first = 0
  const dividerCoordinates = measures.map((s, i): [number, number] => {
    while (first < runs.length && runs[first].to < s - reach) first++
    let shift = 0
    for (let j = first; j < runs.length && runs[j].from <= s + reach; j++) {
      const { from, to, shift: delta } = runs[j]
      shift += delta * ((from === 0 ? 1 : ease(s - from)) - (to >= end ? 0 : ease(s - to)))
    }
    const p = coordinates[i]
    if (!shift) return p
    const a = sample(line.coordinates, line.measures, s - 4), b = sample(line.coordinates, line.measures, s + 4)
    const east = 111320 * Math.cos(p[1] * Math.PI / 180)
    const x = (b[0] - a[0]) * east, y = (b[1] - a[1]) * 111320
    const norm = Math.hypot(x, y)
    if (norm < 1 || east < 1) return p
    return [p[0] + shift * y / norm / east, p[1] - shift * x / norm / 111320]
  })
  return { coordinates, measures, dividerCoordinates }
}
