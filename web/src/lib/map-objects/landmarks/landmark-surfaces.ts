/**
 * The ground a landmark lays down, for objects to stand on.
 *
 * A park built over the water (Little Island on its concrete pots) has no
 * terrain under its lawns: the DEM reads the river, and the trees and
 * benches OSM maps on it would stand at sea level, under the deck. So a
 * model's `grass*` and `path*` triangles that face up are indexed here as it
 * loads, and the object layer asks for the highest of them over a point
 * before it falls back to the terrain (see `LandmarkLayer.standOn`).
 *
 * Only those materials: a tree in a courtyard stays on the ground rather than
 * climbing onto a roof above it, and a model with no planting is never asked.
 * Moving parts are left out. Engine-neutral, like `landmarks.ts`.
 */
import { isStandable } from './landmarks'

/** Cell size, in model metres: a few triangles of a coarse deck each. */
const CELL_M = 4
/** The most cells along either side. */
const MAX_CELLS = 128
/** Least upward share of a triangle's normal for it to count as ground: about 60° of slope. */
const UPWARD = 0.5

type Primitive = {
  position: Float32Array
  index: Uint16Array | Uint32Array
  material: string
  node: number
}

/** Upward ground triangles in a model's plan: glTF x east, z south, y up. */
export type StandingSurface = {
  minX: number
  minZ: number
  cell: number
  cols: number
  rows: number
  /** Nine floats per triangle: three corners, x y z. */
  triangles: Float32Array
  /** Per cell, the triangles whose plan bounds reach it. */
  cells: Uint32Array[]
}

/** Index a model's standable triangles, or null when it has none. */
export function standingSurface(primitives: readonly Primitive[]): StandingSurface | null {
  const corners: number[] = []
  for (const p of primitives) {
    if (p.node !== -1 || !isStandable(p.material)) continue
    const { position: v, index } = p
    for (let t = 0; t + 2 < index.length; t += 3) {
      const [a, b, c] = [index[t] * 3, index[t + 1] * 3, index[t + 2] * 3]
      const [ux, uy, uz] = [v[b] - v[a], v[b + 1] - v[a + 1], v[b + 2] - v[a + 2]]
      const [wx, wy, wz] = [v[c] - v[a], v[c + 1] - v[a + 1], v[c + 2] - v[a + 2]]
      const [nx, ny, nz] = [uy * wz - uz * wy, uz * wx - ux * wz, ux * wy - uy * wx]
      const length = Math.hypot(nx, ny, nz)
      // Either winding: a double-sided lawn is ground whichever way it was wound.
      if (!(length > 0) || Math.abs(ny) / length < UPWARD) continue
      corners.push(v[a], v[a + 1], v[a + 2], v[b], v[b + 1], v[b + 2], v[c], v[c + 1], v[c + 2])
    }
  }
  if (!corners.length) return null
  const triangles = new Float32Array(corners)
  let [minX, minZ, maxX, maxZ] = [Infinity, Infinity, -Infinity, -Infinity]
  for (let i = 0; i < triangles.length; i += 3) {
    minX = Math.min(minX, triangles[i]); maxX = Math.max(maxX, triangles[i])
    minZ = Math.min(minZ, triangles[i + 2]); maxZ = Math.max(maxZ, triangles[i + 2])
  }
  const cell = Math.max(CELL_M, (maxX - minX) / MAX_CELLS, (maxZ - minZ) / MAX_CELLS)
  const cols = Math.max(1, Math.ceil((maxX - minX) / cell))
  const rows = Math.max(1, Math.ceil((maxZ - minZ) / cell))
  const lists: number[][] = Array.from({ length: cols * rows }, () => [])
  const col = (x: number) => Math.min(cols - 1, Math.max(0, Math.floor((x - minX) / cell)))
  const row = (z: number) => Math.min(rows - 1, Math.max(0, Math.floor((z - minZ) / cell)))
  for (let t = 0; t < triangles.length / 9; t++) {
    const o = t * 9
    const xs = [triangles[o], triangles[o + 3], triangles[o + 6]]
    const zs = [triangles[o + 2], triangles[o + 5], triangles[o + 8]]
    for (let j = row(Math.min(...zs)); j <= row(Math.max(...zs)); j++)
      for (let i = col(Math.min(...xs)); i <= col(Math.max(...xs)); i++) lists[j * cols + i].push(t)
  }
  return { minX, minZ, cell, cols, rows, triangles, cells: lists.map(l => Uint32Array.from(l)) }
}

/**
 * Model metres beyond its lawns that an object still stands on them: the
 * nearest edge of the lawn takes it. A planting edge mapped in OSM a little
 * past where a model's deck ends (Little Island's rim, out on its pots' lips)
 * would otherwise drop to the river under the deck.
 */
const EDGE_REACH = 6
const REACH_STEPS = [1.5, 3, 4.5, EDGE_REACH]
const DIRECTIONS = Array.from({ length: 8 }, (_, k) => [Math.cos((k * Math.PI) / 4), Math.sin((k * Math.PI) / 4)])

/**
 * The highest standable surface over a plan point, in model metres up, or
 * null where there is none within `EDGE_REACH`: on it, or else at the
 * nearest ring of points round it that reaches one.
 */
export function surfaceHeight(surface: StandingSurface, x: number, z: number): number | null {
  const on = heightOver(surface, x, z)
  if (on !== null) return on
  const { minX, minZ, cell, cols, rows } = surface
  if (x < minX - EDGE_REACH || z < minZ - EDGE_REACH || x > minX + cols * cell + EDGE_REACH || z > minZ + rows * cell + EDGE_REACH) return null
  for (const r of REACH_STEPS) {
    let best: number | null = null
    for (const [dx, dz] of DIRECTIONS) {
      const y = heightOver(surface, x + dx * r, z + dz * r)
      if (y !== null && (best === null || y > best)) best = y
    }
    if (best !== null) return best
  }
  return null
}

function heightOver(surface: StandingSurface, x: number, z: number): number | null {
  const i = Math.floor((x - surface.minX) / surface.cell)
  const j = Math.floor((z - surface.minZ) / surface.cell)
  if (i < 0 || j < 0 || i >= surface.cols || j >= surface.rows) return null
  const tri = surface.triangles
  let best: number | null = null
  for (const t of surface.cells[j * surface.cols + i]) {
    const o = t * 9
    const [ax, ay, az, bx, by, bz, cx, cy, cz] = tri.subarray(o, o + 9)
    // Barycentric weights in plan; a point on an edge counts for both sides.
    const d = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz)
    if (Math.abs(d) < 1e-9) continue
    const wa = ((bz - cz) * (x - cx) + (cx - bx) * (z - cz)) / d
    const wb = ((cz - az) * (x - cx) + (ax - cx) * (z - cz)) / d
    const wc = 1 - wa - wb
    const e = -1e-6
    if (wa < e || wb < e || wc < e) continue
    const y = wa * ay + wb * by + wc * cy
    if (best === null || y > best) best = y
  }
  return best
}
