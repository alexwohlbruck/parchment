/** Shared and read-only: hand it to GL, never write into it. */
export const IDENTITY_MATRIX = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1])

/** Where a landmark stands, in mercator units; see `project`. */
export type Anchor = { x: number; y: number; z: number; perMetre: number }

/**
 * Clip ← anchor-local metres: the camera matrix, moved to the anchor and
 * scaled from mercator units to metres. Composed in float64 and only then
 * narrowed, which is what keeps a model steady at street zoom.
 */
export function anchorMatrix(camera: ArrayLike<number>, at: Anchor): Float32Array {
  const out = new Float32Array(16)
  const k = at.perMetre
  for (let r = 0; r < 4; r++) {
    out[r] = camera[r] * k
    out[4 + r] = camera[4 + r] * k
    out[8 + r] = camera[8 + r] * k
    out[12 + r] = camera[r] * at.x + camera[4 + r] * at.y + camera[8 + r] * at.z + camera[12 + r]
  }
  return out
}

/**
 * Where the camera stands in the frame `m` (clip ← that frame, column-major)
 * projects from: the point that lands at clip x = y = w = 0. Far off along the
 * view for an orthographic matrix, which has no such point.
 */
export function eyeOf(m: ArrayLike<number>): [number, number, number] {
  // Rows 0, 1 and 3 of m · (x, y, z, 1) = 0, by Cramer's rule.
  const row = (r: number) => [m[r], m[4 + r], m[8 + r], m[12 + r]]
  const [a, b, c] = [row(0), row(1), row(3)]
  const det3 = (p: number[], q: number[], t: number[]) =>
    p[0] * (q[1] * t[2] - q[2] * t[1]) - p[1] * (q[0] * t[2] - q[2] * t[0]) + p[2] * (q[0] * t[1] - q[1] * t[0])
  const d = det3(a, b, c)
  if (Math.abs(d) < 1e-12) return [0, 0, 1e6]
  const col = (i: number) => (v: number[]) => [...v.slice(0, i), -v[3], ...v.slice(i + 1, 3)]
  return [0, 1, 2].map(i => det3(col(i)(a), col(i)(b), col(i)(c)) / d) as [number, number, number]
}

/**
 * Model → anchor-local metres (east, south, up), column-major.
 *
 * glTF's (X east, Y up, Z south) goes to (X, Z, Y), then turns clockwise by
 * `bearing` as seen from above: model north, -Z, ends up pointing at the
 * bearing — (sin b, -cos b) in a frame whose y runs south.
 */
export function localMatrix(bearingDeg: number, scale: number): Float32Array {
  const b = (bearingDeg * Math.PI) / 180
  const c = Math.cos(b) * scale
  const s = Math.sin(b) * scale
  return new Float32Array([
    c, s, 0, // X
    0, 0, scale, // Y
    -s, c, 0, // Z
  ])
}

/** `matrix * translate(origin)`, without pulling in a matrix library. */
export function translate(matrix: ArrayLike<number>, origin: [number, number, number]): Float32Array {
  const out = new Float32Array(16)
  for (let i = 0; i < 16; i++) out[i] = matrix[i]
  const [x, y, z] = origin
  for (let i = 0; i < 4; i++) {
    out[12 + i] = matrix[i] * x + matrix[4 + i] * y + matrix[8 + i] * z + matrix[12 + i]
  }
  return out
}
