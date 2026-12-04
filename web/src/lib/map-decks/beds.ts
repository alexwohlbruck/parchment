/**
 * The road bed past a deck's end where its road carries on along the ground:
 * flat across the road, starting at the deck's own height and easing to the
 * natural ground at no more than BED.grade, with banks down to the ground
 * beside it, carved into the terrain. Barrelman lays the road it draws near
 * deck ends on the same bed (`src/lib/bridge-mesh/bed.ts`), so what it lays
 * lies on the ground here; the two are kept in step.
 */
import { boundsOf, metresPerUnit } from './deck-geometry'
import {
  type Bounds,
  type Chain,
  type DeckSurface,
  type Point,
} from './deck.types'
import type { Elevation } from '@/lib/map-terrain/footprint-carve'

/**
 * Metres the bed reaches past its end at most, and level beyond the road's edges; the steepest it climbs or
 * falls per metre to the ground; how far its banks reach, and how steep they are beside it and back under the deck.
 */
export const BED = { reach: 150, grade: 0.06, shoulder: 3, bankOut: 15, bank: 0.2, under: 0.5 }

/** A bed: its deck end, the unit direction out along the road, the road's half width, and its height at each metre out. */
export type Bed = { key: string; at: Point; out: Point; half: number; profile: number[]; bounds: Bounds }

/** The heights a bed takes out from a deck end at `z`, a metre apart, until it meets the natural ground; null while that is not known. */
function profileOf(at: Point, out: Point, z: number, natural: (p: Point) => number | null): number[] | null {
  const scale = metresPerUnit(at[1])
  const profile = [z]
  for (let k = 1; k <= BED.reach; k++) {
    const n = natural([at[0] + (out[0] * k) / scale, at[1] + (out[1] * k) / scale])
    if (n === null) return null
    if (Number.isNaN(n)) break
    const reach = BED.grade * k
    profile.push(z + Math.min(reach, Math.max(-reach, n - z)))
    if (Math.abs(n - z) <= reach) break
  }
  return profile
}

/** Metres over its baked ground a grounded end may stand; the bake pins one to it. */
const AT_GRADE = 1.5

/** The bed past each end of these road decks that meets a way on the ground; a bed whose ground has not loaded is left out. */
export function bedsOf(stands: Array<{ chain: Chain; surface: DeckSurface }>, natural: (p: Point) => number | null): Bed[] {
  const beds: Bed[] = []
  for (const { chain, surface } of stands) {
    const { points, z, ground } = surface
    if (chain.kind !== 'road' || points.length < 2) continue
    for (const end of [0, 1] as const) {
      const i = end ? points.length - 1 : 0
      // A tile's piece of a deck keeps the whole deck's flags, so an end cut mid-span still reads as grounded.
      if (!chain.grounded[end] || (ground?.length === points.length && Math.abs(z[i] - ground[i]) > AT_GRADE)) continue
      const [at, inner] = [points[i], points[end ? i - 1 : 1]]
      const length = Math.hypot(at[0] - inner[0], at[1] - inner[1])
      if (!length) continue
      const out: Point = [(at[0] - inner[0]) / length, (at[1] - inner[1]) / length]
      const profile = profileOf(at, out, z[i], natural)
      if (!profile) continue
      const half = Math.max(...chain.edges)
      const scale = metresPerUnit(at[1])
      const tip: Point = [at[0] + (out[0] * (profile.length - 1)) / scale, at[1] + (out[1] * (profile.length - 1)) / scale]
      beds.push({ key: `${at[0]},${at[1]}`, at, out, half, profile, bounds: boundsOf([at, tip], half + BED.shoulder + BED.bankOut) })
    }
  }
  return beds
}

/** Where a point lies on a bed: metres out along it and across from its line; null off it. */
function placeOn({ at, out, half, profile }: Bed, [x, y]: Point): { along: number; across: number } | null {
  const scale = metresPerUnit(at[1])
  const [dx, dy] = [(x - at[0]) * scale, (y - at[1]) * scale]
  const along = dx * out[0] + dy * out[1]
  const across = Math.abs(dx * out[1] - dy * out[0])
  if (along < -BED.bankOut || along > profile.length - 1 || across > half + BED.shoulder + BED.bankOut) return null
  return { along, across }
}

const footprints = new WeakMap<Bed, Bounds>()

/** Rounding room for a pixel on a footprint's edge, a few centimetres in mercator units. */
const SLACK = 1e-9

/** The box round every point `placeOn` places on a bed. */
function footprintOf(bed: Bed): Bounds {
  const known = footprints.get(bed)
  if (known) return known
  const { at, out, half, profile } = bed
  const scale = metresPerUnit(at[1])
  const across = half + BED.shoulder + BED.bankOut
  const corners: Point[] = []
  for (const along of [-BED.bankOut, profile.length - 1])
    for (const side of [-across, across]) corners.push([at[0] + (along * out[0] + side * out[1]) / scale, at[1] + (along * out[1] - side * out[0]) / scale])
  const box = boundsOf(corners)
  footprints.set(bed, box)
  return box
}

/** The bed's height at a point, the ground there being `ground`; null off the bed. */
export function bedHeight(bed: Bed, p: Point, ground: number): number | null {
  const on = placeOn(bed, p)
  if (!on) return null
  const { profile, half } = bed
  const s = Math.max(0, on.along)
  const k = Math.min(profile.length - 2, Math.floor(s))
  const top = profile.length < 2 ? profile[0] : profile[k] + (profile[k + 1] - profile[k]) * (s - k)
  const slack = Math.max(BED.bank * (on.across - half - BED.shoulder), -BED.under * on.along)
  if (slack <= 0) return top
  return Math.min(top + slack, Math.max(top - slack, ground))
}

/** The bed nearest its line among those holding a point, as the ground there; null where none does. */
export function onBeds(beds: Bed[], p: Point, ground: number): number | null {
  let best: { across: number; z: number } | null = null
  for (const bed of beds) {
    const on = placeOn(bed, p)
    if (!on || (best && on.across >= best.across)) continue
    const z = bedHeight(bed, p, ground)
    if (z !== null) best = { across: on.across, z }
  }
  return best?.z ?? null
}

/** Carve the beds holding a tile's pixels into it, within `bounds`; whether anything changed. Carving it again changes nothing more. */
export function bedTile(tile: Elevation, [z, tx, ty]: [number, number, number], bounds: Bounds, beds: Bed[]): boolean {
  const n = 2 ** z
  const { dim, border } = tile
  const px = (v: number, t: number) => (v * n - t) * dim
  const [x0, x1] = [Math.max(-border, Math.floor(px(bounds.minX, tx))), Math.min(dim + border - 1, Math.ceil(px(bounds.maxX, tx)))]
  const [y0, y1] = [Math.max(-border, Math.floor(px(bounds.minY, ty))), Math.min(dim + border - 1, Math.ceil(px(bounds.maxY, ty)))]
  const [left, right, top, bottom] = [(tx + x0 / dim) / n, (tx + x1 / dim) / n, (ty + y0 / dim) / n, (ty + y1 / dim) / n]
  // Only the beds that reach these pixels: a city's worth of deck ends tested per pixel is most of the cost.
  const near = beds.filter(bed => {
    const box = footprintOf(bed)
    return box.minX - SLACK <= right && box.maxX + SLACK >= left && box.minY - SLACK <= bottom && box.maxY + SLACK >= top
  })
  if (!near.length) return false
  let changed = false
  for (let y = y0; y <= y1; y++)
    for (let x = x0; x <= x1; x++) {
      const ground = tile.get(x, y)
      const next = onBeds(near, [(tx + x / dim) / n, (ty + y / dim) / n], ground)
      if (next === null || Math.abs(next - ground) < 0.01) continue
      tile.set(x, y, next)
      changed = true
    }
  return changed
}
