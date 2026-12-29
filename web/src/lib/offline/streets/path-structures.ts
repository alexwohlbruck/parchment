/**
 * The bridges and tunnels along a path through a saved street graph, as the
 * server lists them for a route. The graph has them edge by edge; here they are
 * strung together, and brought to the ground past a bridge that ends above it.
 */
import type { RouteStructure, StructurePoint } from '@server/types/unified-routing.types'
import type { StreetGraph } from './street-graph'
import type { StreetPath } from './street-router'

/** Metres between two stretches that still meet. */
const JOINT = 1
/** Metres of a step between two that is left as it is. */
const FLUSH = 0.05
/** Steepest a step is eased, and the grade a path comes down at past a bridge that ends in the air. */
const EASE_GRADE = 0.06
const LANDING_GRADE = 0.1
/** Metres off the ground a structure may end at and need no way down. */
const LANDED = 0.3
/** Metres between two tunnels that end deep, so at no portal, across which they are one with a part unmapped. */
const UNMAPPED = 500

const tenth = (metres: number) => Math.round(metres * 10) / 10
const hundredth = (metres: number | null) => (metres === null ? null : Math.round(metres * 100) / 100)

/** The structure as met from the edge's other end. */
function turned(s: RouteStructure, length: number): RouteStructure {
  return {
    ...s,
    startDistance: length - s.endDistance,
    endDistance: length - s.startDistance,
    ...(s.profile && { profile: s.profile.map(([d, height, above]): StructurePoint => [length - d, height, above]).reverse() }),
  }
}

/** Adds `s` to `found`, or to the last of them where it is the same bridge or tunnel going on. */
function append(found: RouteStructure[], s: RouteStructure): void {
  const last = found[found.length - 1]
  const goesOn = last && s.startDistance - last.endDistance <= JOINT && last.kind === s.kind && last.layer === s.layer &&
    last.deck === s.deck && last.source === s.source && !last.profile === !s.profile
  if (!goesOn) {
    found.push(s)
    return
  }
  last.endDistance = s.endDistance
  last.ways = [...last.ways, ...s.ways.filter(way => way !== last.ways[last.ways.length - 1])]
  if (last.profile && s.profile) last.profile = [...last.profile, ...s.profile.slice(1)]
}

/** Moves one end of a profile by `by` metres, less and less along it. */
function eased(profile: StructurePoint[], atEnd: boolean, by: number): StructurePoint[] {
  const [first, last] = [profile[0][0], profile[profile.length - 1][0]]
  const run = Math.min(last - first, Math.abs(by) / EASE_GRADE)
  if (!(run > 0)) return profile
  const turn = atEnd ? last - run : first + run
  const i = profile.findIndex(p => p[0] > turn)
  const points = [...profile]
  if (i > 0 && profile[i - 1][0] < turn) {
    const [a, b] = [profile[i - 1], profile[i]]
    const t = (turn - a[0]) / (b[0] - a[0])
    const between = (k: 1 | 2) => (a[k] === null || b[k] === null ? null : a[k]! + (b[k]! - a[k]!) * t)
    points.splice(i, 0, [turn, between(1), between(2)])
  }
  return points.map(([d, height, above]) => {
    const add = by * Math.max(0, 1 - (atEnd ? last - d : d - first) / run)
    return [d, height === null ? null : height + add, above === null ? null : above + add]
  })
}

/** Two that touch meet at one height, each going half the way. */
function join(found: RouteStructure[]): void {
  for (let i = 1; i < found.length; i++) {
    const [a, b] = [found[i - 1], found[i]]
    if (!a.profile || !b.profile || b.startDistance - a.endDistance > JOINT) continue
    const [end, start] = [a.profile[a.profile.length - 1], b.profile[0]]
    const step = end[1] !== null && start[1] !== null ? start[1] - end[1] : (start[2] ?? 0) - (end[2] ?? 0)
    if (Math.abs(step) <= FLUSH) continue
    a.profile = eased(a.profile, true, step / 2)
    b.profile = eased(b.profile, false, -step / 2)
  }
}

/**
 * The ways down from structures that end off the ground, among them. Two that
 * are too close for the path to come down between are joined straight. The
 * ground's own height is not known here, so a way down says only how far off it is.
 */
function withLandings(found: RouteStructure[], length: number): RouteStructure[] {
  const out: RouteStructure[] = []
  const ground = (...profile: StructurePoint[]) =>
    out.push({ startDistance: profile[0][0], endDistance: profile[1][0], kind: 'ground', ways: [], source: 'estimated', profile })
  const offGround = (p: StructurePoint | undefined) => (p && Math.abs(p[2] ?? 0) > LANDED ? { height: p[1], above: p[2]! } : null)
  for (let i = 0; i <= found.length; i++) {
    const [before, after] = [found[i - 1], found[i]]
    const [from, to] = [before?.endDistance ?? 0, after?.startDistance ?? length]
    const gap = to - from
    const [down, up] = [offGround(before?.profile?.at(-1)), offGround(after?.profile?.[0])]
    if (gap > JOINT) {
      const [fall, rise] = [down, up].map(end => Math.abs(end?.above ?? 0) / LANDING_GRADE)
      if (down && up && (fall + rise > gap || (down.above < 0 && up.above < 0 && gap <= UNMAPPED))) {
        ground([from, down.height, down.above], [to, up.height, up.above])
      } else {
        if (down) ground([from, null, down.above], [Math.min(to, from + fall), null, down.above * Math.max(0, 1 - gap / fall)])
        if (up) ground([Math.max(from, to - rise), null, up.above * Math.max(0, 1 - gap / rise)], [to, null, up.above])
      }
    }
    if (after) out.push(after)
  }
  return out
}

/**
 * The structures along `path`, an empty list where it stays on the ground.
 * Undefined where the area was saved without them, so that the map looks for
 * its own bridges. `start` is the metres to the path's first node, `length` the whole leg's.
 */
export function pathStructures(graph: StreetGraph, path: StreetPath, start: number, length: number): RouteStructure[] | undefined {
  const { structures } = graph
  if (!structures) return undefined
  const found: RouteStructure[] = []
  let at = start
  for (const { edge, reverse } of path.steps) {
    const metres = graph.edgeLength[edge]
    const along = (structures.get(edge) ?? []).map(({ edge: _, ...s }) => (reverse ? turned(s, metres) : s))
    for (const s of reverse ? along.reverse() : along) {
      // The package rounds: an edge may seem to begin a few centimetres before the last one ended.
      const from = found[found.length - 1]?.endDistance ?? start
      const shifted = (d: number) => Math.max(from, at + d)
      append(found, {
        ...s,
        startDistance: shifted(s.startDistance),
        endDistance: shifted(s.endDistance),
        ...(s.profile && { profile: s.profile.map(([d, height, above]): StructurePoint => [shifted(d), height, above]) }),
      })
    }
    at += metres
  }
  join(found)
  return withLandings(found, length).map(s => ({
    ...s,
    startDistance: tenth(s.startDistance),
    endDistance: tenth(s.endDistance),
    ...(s.profile && { profile: s.profile.map(([d, height, above]): StructurePoint => [tenth(d), hundredth(height), hundredth(above)]) }),
  }))
}
