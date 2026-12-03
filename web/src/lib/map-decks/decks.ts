/**
 * Bridge decks: the geometry behind drawing bridges and elevated roads in 3D.
 *
 * Pure functions, in Web Mercator units (0-1 across the world) for position and
 * metres for height, so the same code can build decks wherever they are drawn.
 *
 *   chains   bridge pieces from many tiles, clipped to their own tiles and
 *            joined end to end into continuous decks
 *   solve    a height for every vertex: an end that meets a road on the ground
 *            sits on the ground, the rest climbs no steeper than a road may to
 *            clear what runs beneath it
 *   mesh     slab, parapets and piers, ready for the GPU
 */

export type Point = [number, number]

export type Piece = {
  points: Point[]
  /** OSM `layer`, at least 1 for a bridge. */
  layer: number
  /** Carriageway width in metres. */
  width: number
  kind: 'road' | 'rail' | 'path'
  /** Zoom and bounds of the tile the piece came from. */
  zoom?: number
  tile?: Bounds
  /** A road's class, `_link` for a slip road. */
  road?: string
}

export type Chain = Piece & {
  /** Whether each end meets a way on the ground. */
  grounded: [boolean, boolean]
  /** Metres from the centreline to the deck's left and right edges: the widest, where they vary. */
  edges: [number, number]
  /** Metres from the centreline to the left and right edges at each vertex, for a deck following its outline. */
  sides?: [number[], number[]]
  /** Metres each side stops short of the start and end: [start left, start right, end left, end right], negative running on past. */
  caps?: [number, number, number, number]
}

/** Metres from a deck's centreline to one side (0 left, 1 right) at a vertex, or `t` of the way to the next. */
export function sideAt(chain: Pick<Chain, 'edges' | 'sides'>, side: 0 | 1, i: number, t = 0): number {
  const s = chain.sides?.[side]
  if (!s) return chain.edges[side]
  return t ? s[i] + (s[Math.min(i + 1, s.length - 1)] - s[i]) * t : s[i]
}

export type Bounds = { minX: number; minY: number; maxX: number; maxY: number }

export const BOX_MIN = 1

const WORLD = 40075016.686

/** Metres per mercator unit at a mercator y. */
export function metresPerUnit(y: number): number {
  const lat = Math.atan(Math.sinh(Math.PI * (1 - 2 * y)))
  return WORLD * Math.cos(lat)
}

/** The stretch of a segment inside a box, as parameters from 0 to 1 along it (Liang-Barsky); null if none. */
function span([x0, y0]: Point, [x1, y1]: Point, b: Bounds): [number, number] | null {
  const dx = x1 - x0
  const dy = y1 - y0
  let t0 = 0
  let t1 = 1
  for (const [p, q] of [[-dx, x0 - b.minX], [dx, b.maxX - x0], [-dy, y0 - b.minY], [dy, b.maxY - y0]]) {
    if (p === 0) {
      if (q < 0) return null
    } else {
      const r = q / p
      if (p < 0) t0 = Math.max(t0, r)
      else t1 = Math.min(t1, r)
    }
  }
  return t0 > t1 ? null : [t0, t1]
}

const lerp = (a: Point, b: Point, t: number): Point => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]

/** A line's bounds, grown by `metres` all round. */
export function boundsOf(points: Point[], metres = 0): Bounds {
  const pad = metres ? metres / metresPerUnit(points[0][1]) : 0
  let [minX, minY, maxX, maxY] = [Infinity, Infinity, -Infinity, -Infinity]
  for (const [x, y] of points) [minX, minY, maxX, maxY] = [Math.min(minX, x), Math.min(minY, y), Math.max(maxX, x), Math.max(maxY, y)]
  return { minX: minX - pad, minY: minY - pad, maxX: maxX + pad, maxY: maxY + pad }
}

export const meets = (a: Bounds, b: Bounds) => a.minX <= b.maxX && b.minX <= a.maxX && a.minY <= b.maxY && b.minY <= a.maxY

export const holds = (b: Bounds, [x, y]: Point) => x >= b.minX && x <= b.maxX && y >= b.minY && y <= b.maxY

/** A line cut to a box, as the runs of it that lie inside. */
export function clip(points: Point[], b: Bounds): Point[][] {
  const runs: Point[][] = []
  let run: Point[] = []
  const flush = () => {
    if (run.length >= 2) runs.push(run)
    run = []
  }
  for (let i = 1; i < points.length; i++) {
    const inside = span(points[i - 1], points[i], b)
    if (!inside) {
      flush()
      continue
    }
    if (!run.length) run.push(lerp(points[i - 1], points[i], inside[0]))
    run.push(lerp(points[i - 1], points[i], inside[1]))
    if (inside[1] < 1) flush()
  }
  flush()
  return runs
}

/**
 * Where a point lies beside a line: metres from it, which side (left in the
 * sense of `deckMesh`), and whether it falls alongside a segment rather than
 * off either end of the line. `segments`, by the index of their second
 * point, limits the search to those.
 */
export function beside(points: Point[], q: Point, segments?: number[]): { distance: number; left: boolean; alongside: boolean; segment: number; t: number } {
  let best = { distance: Infinity, left: true, alongside: false, segment: 1, t: 0 }
  const scale = metresPerUnit(q[1])
  const count = segments ? segments.length : points.length - 1
  for (let k = 0; k < count; k++) {
    const i = segments ? segments[k] : k + 1
    const [a, b] = [points[i - 1], points[i]]
    const dx = b[0] - a[0]
    const dy = b[1] - a[1]
    const raw = ((q[0] - a[0]) * dx + (q[1] - a[1]) * dy) / (dx * dx + dy * dy || 1)
    const t = Math.max(0, Math.min(1, raw))
    const distance = Math.hypot(a[0] + dx * t - q[0], a[1] + dy * t - q[1]) * scale
    if (distance < best.distance) {
      const alongside = (raw >= 0 || i > 1) && (raw <= 1 || i < points.length - 1)
      best = { distance, left: (q[0] - a[0]) * -dy + (q[1] - a[1]) * dx > 0, alongside, segment: i, t }
    }
  }
  return best
}

/** Distances along a chain in metres, from its first point. */
export function along(points: Point[]): number[] {
  const out = [0]
  for (let i = 1; i < points.length; i++) {
    const [x0, y0] = points[i - 1]
    const [x1, y1] = points[i]
    out.push(out[i - 1] + Math.hypot(x1 - x0, y1 - y0) * metresPerUnit((y0 + y1) / 2))
  }
  return out
}

/** A line's segments by grid cell, each by the index of its second point. */
type SegmentIndex = { cell: number; cells: Map<number, number[]> }

/** Metres across a cell of a segment index. */
const INDEX_CELL = 24

const cellKey = (x: number, y: number) => x * 4194304 + y

function segmentIndex(points: Point[]): SegmentIndex {
  const cell = INDEX_CELL / metresPerUnit(points[0][1])
  const cells = new Map<number, number[]>()
  for (let i = 1; i < points.length; i++) {
    const [a, b] = [points[i - 1], points[i]]
    for (let x = Math.floor(Math.min(a[0], b[0]) / cell); x <= Math.floor(Math.max(a[0], b[0]) / cell); x++)
      for (let y = Math.floor(Math.min(a[1], b[1]) / cell); y <= Math.floor(Math.max(a[1], b[1]) / cell); y++) {
        const list = cells.get(cellKey(x, y))
        if (list) list.push(i)
        else cells.set(cellKey(x, y), [i])
      }
  }
  return { cell, cells }
}

/** The segments of an indexed line that may lie within `metres` of a point; a segment can appear more than once. */
function nearSegments({ cell, cells }: SegmentIndex, p: Point, metres: number): number[] {
  const r = metres / metresPerUnit(p[1])
  const out: number[] = []
  for (let x = Math.floor((p[0] - r) / cell); x <= Math.floor((p[0] + r) / cell); x++)
    for (let y = Math.floor((p[1] - r) / cell); y <= Math.floor((p[1] + r) / cell); y++) {
      const list = cells.get(cellKey(x, y))
      if (list) for (const i of list) out.push(i)
    }
  return out
}

/** A line with points added so no segment is longer than `step` metres. */
export function densify(points: Point[], step: number): Point[] {
  const out: Point[] = points.length ? [points[0]] : []
  for (let i = 1; i < points.length; i++) {
    const [a, b] = [points[i - 1], points[i]]
    const metres = Math.hypot(b[0] - a[0], b[1] - a[1]) * metresPerUnit((a[1] + b[1]) / 2)
    const n = Math.max(1, Math.ceil(metres / step))
    for (let k = 1; k <= n; k++) out.push([a[0] + ((b[0] - a[0]) * k) / n, a[1] + ((b[1] - a[1]) * k) / n])
  }
  return out
}

/** The convex hull of some points (monotone chain). */
export function convexHull(points: Point[]): Point[] {
  const ps = [...points].sort((a, b) => a[0] - b[0] || a[1] - b[1])
  if (ps.length < 3) return ps
  const cross = (o: Point, a: Point, b: Point) => (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
  const half = (list: Point[]) => {
    const h: Point[] = []
    for (const q of list) {
      while (h.length >= 2 && cross(h[h.length - 2], h[h.length - 1], q) <= 0) h.pop()
      h.push(q)
    }
    return h.slice(0, -1)
  }
  return [...half(ps), ...half([...ps].reverse())]
}

/**
 * Triangles for the GPU. Where `low`, `bias` and `spread` are kept, every
 * vertex has them: its colour below street zoom, metres it is drawn toward the
 * eye, and for a painted line's vertex the way out from the line's middle
 * (mercator units a metre) with its half width in metres.
 */
/** `lift`: metres per unit of terrain exaggeration past 1 a vertex rises, where it stands its true height over the exaggerated ground. */
export type Mesh = { position: number[]; normal: number[]; color: number[]; low?: number[]; bias?: number[]; spread?: number[]; lift?: number[] }

/** A mesh that keeps low colours and biases. */
export const deckMeshOut = (): Required<Omit<Mesh, 'lift'>> & Pick<Mesh, 'lift'> => ({ position: [], normal: [], color: [], low: [], bias: [], spread: [] })

/** One vertex onto a mesh, with its low colour and bias where the mesh keeps them. */
export function vertex(out: Mesh, p: ArrayLike<number>, n: ArrayLike<number>, color: ArrayLike<number>, low: ArrayLike<number> = color, bias = 0, spread: ArrayLike<number> = NO_SPREAD) {
  out.position.push(p[0], p[1], p[2])
  out.normal.push(n[0], n[1], n[2])
  out.color.push(color[0], color[1], color[2])
  out.low?.push(low[0], low[1], low[2])
  out.bias?.push(bias)
  out.spread?.push(spread[0], spread[1], spread[2])
}

const NO_SPREAD = [0, 0, 0]

/** Metres toward the eye a deck's surface is drawn where it lies on the ground, fading to none `fade` metres up: the drawn terrain is coarser than the deck's. */
export const TOUCHDOWN = { bias: 1.5, fade: 3 }

/** Whether a point lies inside a polygon's rings, by the even-odd rule. */
export function inside(point: Point, rings: Point[][]): boolean {
  const x = point[0], y = point[1]
  let hit = false
  for (const ring of rings)
    for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
      const xi = ring[i][0], yi = ring[i][1], xj = ring[j][0], yj = ring[j][1]
      if (yi > y !== yj > y && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) hit = !hit
    }
  return hit
}

/** A drawn segment of a deck's top: its four corners, as mercator x, y and metres up. */
export type Top = [number[], number[], number[], number[]]

/** The height of a deck's drawn top over a point, from the two triangles of its segment `i` (as `deckMesh` splits it); null outside both. */
export function topZ(deck: DeckSurface, i: number, p: Point): number | null {
  // The nearest centreline segment is not always the drawn one over a point at a bend or a skewed end.
  for (const j of [i, i - 1, i + 1]) {
    const q = deck.tops?.[j - 1]
    if (!q) continue
    for (const [a, b, c] of [[q[0], q[1], q[2]], [q[0], q[2], q[3]]]) {
      const w = barycentric(a, b, c, p)
      if (w && w[0] >= -1e-6 && w[1] >= -1e-6 && w[0] + w[1] <= 1 + 1e-6) return w[0] * a[2] + w[1] * b[2] + (1 - w[0] - w[1]) * c[2]
    }
  }
  return null
}

/** A point's weights on a triangle's first two corners (the third takes the rest); null for a flat triangle. */
function barycentric(a: number[], b: number[], c: number[], p: Point): [number, number] | null {
  const det = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
  if (!det) return null
  return [((b[1] - c[1]) * (p[0] - c[0]) + (c[0] - b[0]) * (p[1] - c[1])) / det, ((c[1] - a[1]) * (p[0] - c[0]) + (a[0] - c[0]) * (p[1] - c[1])) / det]
}

/**
 * A solved deck as things are laid on it; `bias` per point and `low` as in `Mesh`, `ground` beneath each point,
 * `sidewalks` where its top beside its carriageway is already drawn as walkway.
 */
export type DeckSurface = { points: Point[]; z: number[]; d: number[]; width: number; bounds?: Bounds; bias?: number[]; low?: number[]; ground?: number[]; lift?: number[]; kind?: Piece['kind']; edges?: [Point[], Point[]]; tops?: Top[]; sidewalks?: boolean; roofed?: boolean }

/** A point over a deck: which deck, how far off its centreline, its height there, and the segment beneath. */
export type Hit = { deck: number; distance: number; z: number; segment: number; t: number }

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

/** A way near a deck, and its half width in metres. */
export type UnderWay = { points: Point[]; half: number; bounds: Bounds }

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

/** A profile served as decimetres joined by commas, in metres. */
export function parseProfile(text: unknown): number[] {
  return typeof text === 'string' && text ? text.split(',').map(v => Number(v) / 10) : []
}

/** A served deck's exact samples: the first as lng,lat and each after as a step from the last, in 1e-7 degrees. */
export function parseLine(text: unknown): Array<[number, number]> {
  if (typeof text !== 'string' || !text) return []
  let [x, y] = [0, 0]
  return text.split(';').map(pair => {
    const [dx, dy] = pair.split(',').map(Number)
    ;[x, y] = [x + dx, y + dy]
    return [x / 1e7, y / 1e7] as [number, number]
  })
}

/**
 * A line's left and right edges, `edges` metres out, relative to `origin`.
 * Mitred at each vertex, the mitre capped so a hairpin does not spike.
 */
export function outline(pts: Point[], edges: [number, number], origin: Point): Array<{ left: Point; right: Point }> {
  const n = pts.length
  const scale = 1 / metresPerUnit(pts[Math.floor(n / 2)][1])
  const [toLeft, toRight] = edges.map(e => e * scale)
  return pts.map((p, i) => {
    const a = pts[Math.max(0, i - 1)]
    const b = pts[Math.min(n - 1, i + 1)]
    let tx = b[0] - a[0]
    let ty = b[1] - a[1]
    const len = Math.hypot(tx, ty) || 1
    tx /= len
    ty /= len
    let nx = -ty
    let ny = tx
    let m = 1
    if (i > 0 && i < n - 1) {
      const ux = (p[0] - a[0]) / (Math.hypot(p[0] - a[0], p[1] - a[1]) || 1)
      const uy = (p[1] - a[1]) / (Math.hypot(p[0] - a[0], p[1] - a[1]) || 1)
      const dot = nx * -uy + ny * ux
      m = 1 / Math.max(0.5, Math.abs(dot))
    }
    nx *= m
    ny *= m
    return {
      left: [p[0] + nx * toLeft - origin[0], p[1] + ny * toLeft - origin[1]] as Point,
      right: [p[0] - nx * toRight - origin[0], p[1] - ny * toRight - origin[1]] as Point,
    }
  })
}

/** A triangle onto a mesh, flat-shaded by its winding. */
export function triangle(out: Mesh, a: number[], b: number[], c: number[], color: number[]) {
  const ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2]
  const vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2]
  const nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx
  const l = Math.hypot(nx, ny, nz) || 1
  const n = [nx / l, ny / l, nz / l]
  vertex(out, a, n, color)
  vertex(out, b, n, color)
  vertex(out, c, n, color)
}

/** Two triangles, a-b-c and a-c-d. */
export function quad(out: Mesh, a: number[], b: number[], c: number[], d: number[], color: number[]) {
  triangle(out, a, b, c, color)
  triangle(out, a, c, d, color)
}

/** A web-mercator point, 0-1 across the world, for a longitude and latitude. */
export function mercator([lng, lat]: number[]): Point {
  const s = Math.sin((lat * Math.PI) / 180)
  return [(lng + 180) / 360, 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)]
}

export function unmercator([x, y]: Point): [number, number] {
  return [x * 360 - 180, (Math.atan(Math.sinh(Math.PI * (1 - 2 * y))) * 180) / Math.PI]
}

export const linesOf = (geometry: any): number[][][] =>
  geometry?.type === 'LineString' ? [geometry.coordinates]
  : geometry?.type === 'MultiLineString' ? geometry.coordinates
  : []
