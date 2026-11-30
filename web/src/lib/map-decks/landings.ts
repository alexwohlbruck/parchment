/**
 * The ground levelled to a deck where it comes down to the road. The terrain
 * drawn is rarely the ground a deck was baked on, so an end that should meet
 * its road would stand a step above it or sink below. Under the stretch at
 * grade, the ground takes the deck's own height, and eases back to its own
 * along the road past the end and off to each side.
 */
import { boundsOf, metresPerUnit, type Bounds, type Chain, type DeckSurface, type Point } from './decks'
import type { Elevation } from '@/lib/map-terrain/carve'

/** Metres over the baked ground a deck still counts as on it. */
export const AT_GRADE = 1.5
/** How far the ground may stray from the deck's height per metre past its end, along the road, and per metre off to either side. */
const ROAD_GRADE = 0.08
const BANK = 0.6
/** Metres of road past the end, and off to each side, the levelling reaches. */
const RUN_OUT = 40
const BANK_OUT = 6
/** Metres past the edges the ground stays at the deck's height, and how far under its surface, so the two never fight. */
const SHOULDER = 0.5
const SINK = 0.3

/** A levelled stretch: its line from the deck's end inward, the deck's height along it, and its half widths. */
export type Landing = { points: Point[]; z: number[]; half: [number, number]; bounds: Bounds }

/** Each at-grade end of these decks, keyed by where it lies. */
export function landings(stands: Array<{ chain: Chain; surface: DeckSurface }>): Map<string, Landing> {
  const out = new Map<string, Landing>()
  for (const { chain, surface } of stands) {
    const { points, z, ground } = surface
    if (chain.kind !== 'road' || !ground || ground.length !== points.length || points.length < 2) continue
    const half: [number, number] = [chain.edges[0], chain.edges[1]]
    for (const end of [0, 1] as const) {
      const order = end ? points.map((_, i) => points.length - 1 - i) : points.map((_, i) => i)
      if (Math.abs(z[order[0]] - ground[order[0]]) > AT_GRADE) continue
      let run = 1
      while (run < order.length - 1 && Math.abs(z[order[run]] - ground[order[run]]) <= AT_GRADE) run++
      const kept = order.slice(0, run + 1)
      const line = kept.map(i => points[i])
      out.set(`${line[0][0]},${line[0][1]}`, { points: line, z: kept.map(i => z[i]), half, bounds: boundsOf(line, RUN_OUT + Math.max(...half) + BANK_OUT) })
    }
  }
  return out
}

/** The deck's height nearest a point and how far the ground there may stray from it, in metres; null where the landing does not reach. */
export function landingAt({ points, z, half }: Landing, [x, y]: Point): { z: number; slack: number } | null {
  const scale = metresPerUnit(y)
  let best: { off: number; past: number; z: number; side: 0 | 1 } | null = null
  // The first piece runs on back past the end, as the road the deck lands on.
  for (let i = 0; i < points.length - 1; i++) {
    const [a, b] = [points[i], points[i + 1]]
    const [ex, ey] = [b[0] - a[0], b[1] - a[1]]
    const length2 = ex * ex + ey * ey
    if (!length2) continue
    const raw = ((x - a[0]) * ex + (y - a[1]) * ey) / length2
    const t = Math.min(1, i === 0 ? raw : Math.max(0, raw))
    const past = t < 0 ? -t * Math.sqrt(length2) * scale : 0
    const [dx, dy] = [x - a[0] - ex * Math.max(0, t), y - a[1] - ey * Math.max(0, t)]
    const across = t < 0 ? Math.abs(dx * -ey + dy * ex) / Math.sqrt(length2) : Math.hypot(dx, dy)
    const off = across * scale
    if (best && off + past >= best.off + best.past) continue
    best = { off, past, z: z[i] + (z[i + 1] - z[i]) * Math.max(0, t) - SINK, side: dx * -ey + dy * ex >= 0 ? 0 : 1 }
  }
  if (!best || best.past > RUN_OUT) return null
  const beside = best.off - half[best.side] - SHOULDER
  if (beside > BANK_OUT) return null
  return { z: best.z, slack: best.past * ROAD_GRADE + Math.max(0, beside) * BANK }
}

/** Hold a tile's ground within reach of a landing's height; whether anything changed. Carving it again changes nothing more. */
export function landTile(tile: Elevation, [z, tx, ty]: [number, number, number], landing: Landing): boolean {
  const n = 2 ** z
  const { dim, border } = tile
  const { bounds } = landing
  const px = (v: number, t: number) => (v * n - t) * dim
  const [x0, x1] = [Math.max(-border, Math.floor(px(bounds.minX, tx))), Math.min(dim + border - 1, Math.ceil(px(bounds.maxX, tx)))]
  const [y0, y1] = [Math.max(-border, Math.floor(px(bounds.minY, ty))), Math.min(dim + border - 1, Math.ceil(px(bounds.maxY, ty)))]
  let changed = false
  for (let y = y0; y <= y1; y++)
    for (let x = x0; x <= x1; x++) {
      const at = landingAt(landing, [(tx + x / dim) / n, (ty + y / dim) / n])
      if (!at) continue
      const ground = tile.get(x, y)
      const next = Math.min(at.z + at.slack, Math.max(at.z - at.slack, ground))
      if (Math.abs(next - ground) < 0.05) continue
      tile.set(x, y, next)
      changed = true
    }
  return changed
}
