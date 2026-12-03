import { type Point, type Chain, type Bounds } from '@/lib/map-decks/deck.types'

/** Metres from a deck's centreline to one side (0 left, 1 right) at a vertex, or `t` of the way to the next. */
export function sideAt(chain: Pick<Chain, 'edges' | 'sides'>, side: 0 | 1, i: number, t = 0): number {
  const s = chain.sides?.[side]
  if (!s) return chain.edges[side]
  return t ? s[i] + (s[Math.min(i + 1, s.length - 1)] - s[i]) * t : s[i]
}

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
export type SegmentIndex = { cell: number; cells: Map<number, number[]> }

/** Metres across a cell of a segment index. */
export const INDEX_CELL = 24

export const cellKey = (x: number, y: number) => x * 4194304 + y

export function segmentIndex(points: Point[]): SegmentIndex {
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
export function nearSegments({ cell, cells }: SegmentIndex, p: Point, metres: number): number[] {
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
