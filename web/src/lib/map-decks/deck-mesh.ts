import { type Point, type Mesh, type DeckSurface } from '@/lib/map-decks/deck.types'
import { metresPerUnit } from '@/lib/map-decks/deck-geometry'

export const BOX_MIN = 1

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
