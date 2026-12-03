import {
  type Point,
  type Chain,
  type DeckSurface,
  type Hit,
  type UnderWay,
} from '@/lib/map-decks/deck.types'
import {
  sideAt,
  metresPerUnit,
  holds,
  beside,
  along,
  type SegmentIndex,
  INDEX_CELL,
  cellKey,
  segmentIndex,
  nearSegments,
} from '@/lib/map-decks/deck-geometry'
import { topZ } from '@/lib/map-decks/deck-mesh'

/** Every deck segment by grid cell, grown by its deck's half width: each point looks only in its own cell. */
type SurfaceIndex = { cell: number; cells: Map<number, Array<[number, number]>> }

const surfaceIndexes = new WeakMap<DeckSurface[], SurfaceIndex>()

function surfaceIndex(decks: DeckSurface[]): SurfaceIndex {
  let index = surfaceIndexes.get(decks)
  if (index) return index
  const cell = INDEX_CELL / metresPerUnit(decks[0]?.points[0]?.[1] ?? 0.5)
  const cells = new Map<number, Array<[number, number]>>()
  decks.forEach((deck, k) => {
    const pad = (deck.width / 2 + 0.5) / metresPerUnit(deck.points[0][1])
    for (let i = 1; i < deck.points.length; i++) {
      const [a, b] = [deck.points[i - 1], deck.points[i]]
      for (let x = Math.floor((Math.min(a[0], b[0]) - pad) / cell); x <= Math.floor((Math.max(a[0], b[0]) + pad) / cell); x++)
        for (let y = Math.floor((Math.min(a[1], b[1]) - pad) / cell); y <= Math.floor((Math.max(a[1], b[1]) + pad) / cell); y++) {
          const list = cells.get(cellKey(x, y))
          if (list) list.push([k, i])
          else cells.set(cellKey(x, y), [[k, i]])
        }
    }
  })
  surfaceIndexes.set(decks, (index = { cell, cells }))
  return index
}

/** The decks under a point, each at its nearest segment. */
function hitsAt(decks: DeckSurface[], p: Point): Hit[] {
  const { cell, cells } = surfaceIndex(decks)
  const scale = metresPerUnit(p[1])
  const best = new Map<number, Hit>()
  for (const [k, i] of cells.get(cellKey(Math.floor(p[0] / cell), Math.floor(p[1] / cell))) ?? []) {
    const deck = decks[k]
    const [a, b] = [deck.points[i - 1], deck.points[i]]
    const dx = b[0] - a[0]
    const dy = b[1] - a[1]
    const t = Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / (dx * dx + dy * dy || 1)))
    const distance = Math.hypot(a[0] + dx * t - p[0], a[1] + dy * t - p[1]) * scale
    if (distance < deck.width / 2 + 0.5 && distance < (best.get(k)?.distance ?? Infinity))
      best.set(k, { deck: k, distance, z: topZ(deck, i, p) ?? deck.z[i - 1] + (deck.z[i] - deck.z[i - 1]) * t, segment: i, t })
  }
  return [...best.values()].sort((a, b) => a.deck - b.deck)
}

function hitsUnder(points: Point[], decks: DeckSurface[]): Hit[][] {
  return decks.length ? points.map(p => hitsAt(decks, p)) : points.map(() => [])
}

const nearest = (hits: Hit[]) => hits.reduce((a, b) => (b.distance < a.distance ? b : a))

/** A value kept per point of a deck (its bias, its ground), where a hit lies. */
export function atHit(values: number[] | undefined, hit: Hit): number {
  if (!values) return 0
  return values[hit.segment - 1] + (values[hit.segment] - values[hit.segment - 1]) * hit.t
}

/** Degrees past the best-aligned deck that another may stray from a mark's heading and still run its way. */
const ALIGNED = 12

/** The hits whose deck runs the way of the step (dx, dy), or across it. */
function runningWith(hits: Hit[], decks: DeckSurface[], dx: number, dy: number, across: boolean): Hit[] {
  const length = Math.hypot(dx, dy)
  if (hits.length < 2 || !length) return hits
  const off = hits.map(hit => {
    const [a, b] = [decks[hit.deck].points[hit.segment - 1], decks[hit.deck].points[hit.segment]]
    const cos = Math.min(1, Math.abs((dx * (b[0] - a[0]) + dy * (b[1] - a[1])) / (length * (Math.hypot(b[0] - a[0], b[1] - a[1]) || 1))))
    const angle = (Math.acos(cos) * 180) / Math.PI
    return across ? 90 - angle : angle
  })
  const best = Math.min(...off)
  return hits.filter((_, i) => off[i] <= best + ALIGNED)
}

/** Metres within which a line that follows a centreline counts two decks as equally near. */
const CENTRED_TIE = 0.25

/**
 * One mark's lines and rings lifted onto the deck it belongs to where decks
 * cross or stack: the nearest deck running its way, never a jump between levels.
 * A `centred` line, such as a route, follows whichever centreline it is on.
 * `under` says which deck each point was laid on, and where.
 */
export function onOwnDeck(
  lines: Point[][],
  rings: Point[][],
  decks: DeckSurface[],
  { across = false, centred = false }: { across?: boolean; centred?: boolean } = {},
): Record<'lines' | 'rings', Array<Array<number | null>>> & { under: Record<'lines' | 'rings', Array<Array<Hit | null>>> } {
  const all = [...lines, ...rings]
  const hits = all.map(line => hitsUnder(line, decks))
  const split = <T>(v: T[]) => ({ lines: v.slice(0, lines.length), rings: v.slice(lines.length) })
  const result = (laid: Array<Array<Hit | null>>) => ({ ...split(laid.map(line => line.map(h => h?.z ?? null))), under: split(laid) })
  if (hits.every(line => line.every(h => h.length < 2))) return result(hits.map(line => line.map(h => h[0] ?? null)))
  const votes = new Map<number, number>()
  for (const [l, line] of all.entries())
    for (let i = 1; i < line.length; i++) {
      const both = hits[l][i].filter(h => hits[l][i - 1].some(g => g.deck === h.deck))
      if (!both.length) continue
      const { deck } = nearest(runningWith(both, decks, line[i][0] - line[i - 1][0], line[i][1] - line[i - 1][1], across))
      votes.set(deck, (votes.get(deck) ?? 0) + Math.hypot(line[i][0] - line[i - 1][0], line[i][1] - line[i - 1][1]))
    }
  const owner = votes.size ? [...votes].reduce((a, b) => (b[1] > a[1] ? b : a))[0] : -1
  return result(all.map((line, l) => {
    // A ring's corners have no heading of their own; a line's points keep to the decks running their way.
    const candidates = l >= lines.length ? hits[l] : hits[l].map((h, i) => {
      const [a, b] = [line[Math.max(0, i - 1)], line[Math.min(line.length - 1, i + 1)]]
      return runningWith(h, decks, b[0] - a[0], b[1] - a[1], across)
    })
    const laid: Array<Hit | null> = line.map(() => null)
    const lay = (i: number, last: number | null) => {
      let here = candidates[i]
      if (!here.length) return last
      if (centred) {
        const closest = nearest(here).distance
        here = here.filter(h => h.distance <= closest + CENTRED_TIE)
      }
      const own = here.find(h => h.deck === owner)
      laid[i] = own ?? (last === null ? nearest(here) : here.reduce((a, b) => (Math.abs(b.z - last) < Math.abs(a.z - last) ? b : a)))
      return laid[i]!.z
    }
    const start = Math.max(0, candidates.findIndex(here => here.some(h => h.deck === owner)))
    let last: number | null = null
    for (let i = start; i < line.length; i++) last = lay(i, last)
    last = laid[start]?.z ?? null
    for (let i = start - 1; i >= 0; i--) last = lay(i, last)
    return laid
  }))
}

/** Metres past a deck's edge an object may stand and still be on it, and how closely a linear one must run with it, as a cosine. */
const STAND_SLACK = 0.5

const STAND_ALIGNED = Math.cos((25 * Math.PI) / 180)

/**
 * The deck an object at `p` stands on: the surface's height there and how far
 * it stands over the ground, from the deck whose centreline is nearest. A
 * linear object (`along`, east and south) only stands on a deck it runs with.
 */
const standIndexes = new WeakMap<Chain, { index: SegmentIndex; reach: number } | null>()

/** A deck's segments by cell, with the farthest from its centreline a point can stand on it. */
function standIndex(chain: Chain) {
  let indexed = standIndexes.get(chain)
  if (indexed === undefined) {
    const reach = Math.max(...chain.edges) + STAND_SLACK
    indexed = chain.points.length > 1 && Number.isFinite(reach) ? { index: segmentIndex(chain.points), reach } : null
    standIndexes.set(chain, indexed)
  }
  return indexed
}

export function standing(decks: Array<{ chain: Chain; surface: DeckSurface }>, p: Point, along?: [number, number]): { z: number; height: number; lift: number } | null {
  let best: { z: number; height: number; lift: number; distance: number } | null = null
  for (const { chain, surface } of decks) {
    if (surface.bounds && !holds(surface.bounds, p)) continue
    const indexed = standIndex(chain)
    const near = beside(chain.points, p, indexed ? nearSegments(indexed.index, p, indexed.reach) : undefined)
    if (!near.alongside || near.distance > sideAt(chain, near.left ? 0 : 1, near.segment - 1, near.t) + STAND_SLACK) continue
    if (best && near.distance >= best.distance) continue
    const [a, b] = [chain.points[near.segment - 1], chain.points[near.segment]]
    if (along && Math.abs(along[0] * (b[0] - a[0]) + along[1] * (b[1] - a[1])) < STAND_ALIGNED * Math.hypot(along[0], along[1]) * (Math.hypot(b[0] - a[0], b[1] - a[1]) || 1)) continue
    const at = (v: number[]) => v[near.segment - 1] + (v[near.segment] - v[near.segment - 1]) * near.t
    best = { z: at(surface.z), height: at(surface.z) - at(surface.ground ?? surface.z), lift: surface.lift ? at(surface.lift) : at(surface.z), distance: near.distance }
  }
  return best && { z: best.z, height: best.height, lift: best.lift }
}

/** Whether a linear object (`along`, east and south) runs with one of the ways, within `reach` metres of its edge. */
export function runsWith(ways: UnderWay[], p: Point, along: [number, number], reach: number): boolean {
  return ways.some(w => {
    if (!holds(w.bounds, p)) return false
    const near = beside(w.points, p)
    if (near.distance > w.half + reach) return false
    const [a, b] = [w.points[near.segment - 1], w.points[near.segment]]
    return Math.abs(along[0] * (b[0] - a[0]) + along[1] * (b[1] - a[1])) >= STAND_ALIGNED * Math.hypot(along[0], along[1]) * (Math.hypot(b[0] - a[0], b[1] - a[1]) || 1)
  })
}

/** Whether an object over a deck is a way's under it: a linear one running with it, a point one beside it but not over it. */
export function underWay(ways: UnderWay[], p: Point, along?: [number, number]): boolean {
  if (along) return runsWith(ways, p, along, UNDER_SLACK)
  return ways.some(w => {
    if (!holds(w.bounds, p)) return false
    const { distance } = beside(w.points, p)
    return distance > w.half && distance <= w.half + UNDER_SLACK
  })
}

/** Metres beside a way under a deck that are its, not the deck's. */
export const UNDER_SLACK = 3
