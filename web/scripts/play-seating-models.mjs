/**
 * Café furniture and play equipment, for `build-3d-objects.mjs`.
 *
 * Written from usual real sizes in metres, y up and the front facing -z like
 * the rest of the furniture. Close up each has rounded edges and 150 to 600
 * triangles; from afar only its outline in a few solids.
 *
 * Sizes, all common catalogue and playground-guide figures:
 * - Bistro table 70 cm across and 74 high; chair 42 wide, seat at 45, back to 82.
 * - Parasol 2.7 m across, its edge at 2.1 and its top at 2.6, on a 50 cm foot.
 * - Play deck at 1.2 m (0.9 for the small one), guards 75 cm over it, posts 10 cm.
 * - Slide bed 50 cm wide falling at about 37 degrees to a run-out 25 cm up.
 * - Swing beam at 2.3 m, seats 45 cm wide at 45, frame legs spread 1.7 m.
 * - Climbing dome 3 m across and 1.5 high, in 4 cm tube (drawn 5).
 * - Seesaw plank 3 m at 55 cm; roundabout 1.8 m across, deck at 18 cm;
 *   sandpit 3 m square with a 25 cm seat board; spring rider seat at 50 cm.
 */

const NEAR = { near: true, seg: 2, round: 16, pipe: 6, bevel: 0.012 }
// For what has much of everything: round posts of five sides, plain edges.
const LEAN = { ...NEAR, lean: true, bevel: 0 }
const FAR = { near: false, seg: 0, round: 8, pipe: 3, bevel: 0 }
const { cos, sin, PI, hypot, max, min } = Math

/** @param tools the mesh helpers of build-3d-objects: `mesh`, `face`, `quad`, `lathe`, `extrude`, `earClip` */
export function playSeating({ mesh, face, quad, lathe, extrude, earClip }) {
  /** Parts by role: `p.wood` makes one on first use. */
  const roles = () => new Proxy({}, { get: (all, role) => (all[role] ??= mesh()) })
  const list = parts => Object.entries(parts).map(([role, m]) => ({ role, ...m }))
  const model = (make, close = NEAR) => {
    const build = q => () => { const p = {}; make(new Proxy(p, { get: (all, role) => (all[role] ??= mesh()) }), q); return list(p) }
    return Object.assign(build(close), { far: build(FAR), soft: true })
  }

  /**
   * Wind what `make` adds so that it faces out: a closed solid holds a positive
   * volume. Solids that touch share edges, which the pack's own check cannot turn.
   */
  function outwards(m, make) {
    const from = m.index.length
    make()
    const at = v => m.position.slice(v * 3, v * 3 + 3)
    const o = at(m.index[from])
    let volume = 0
    for (let i = from; i < m.index.length; i += 3) {
      const [a, b, c] = [0, 1, 2].map(k => at(m.index[i + k]).map((v, n) => v - o[n]))
      volume += a[0] * (b[1] * c[2] - b[2] * c[1]) - a[1] * (b[0] * c[2] - b[2] * c[0]) + a[2] * (b[0] * c[1] - b[1] * c[0])
    }
    if (volume >= 0) return m
    for (let i = from; i < m.index.length; i += 3) {
      ;[m.index[i + 1], m.index[i + 2]] = [m.index[i + 2], m.index[i + 1]]
      for (let k = 0; k < 3; k++) for (let n = 0; n < 3; n++) m.normal[m.index[i + k] * 3 + n] *= -1
    }
    return m
  }
  const turned = (m, sides, profile) => outwards(m, () => lathe(m, sides, profile))

  /** A round bar between two points, `r` thick; `r1` at its far end. */
  const tube = (m, ...bar) => outwards(m, () => tubeFaces(m, ...bar))
  function tubeFaces(m, a, b, r, sides, r1 = r) {
    const d = [0, 1, 2].map(k => b[k] - a[k])
    const l = hypot(...d) || 1
    const w = d.map(v => v / l)
    const s = Math.abs(w[1]) > 0.9 ? [1, 0, 0] : [0, 1, 0]
    const cross = (p, q) => [p[1] * q[2] - p[2] * q[1], p[2] * q[0] - p[0] * q[2], p[0] * q[1] - p[1] * q[0]]
    const u = cross(s, w); const n = hypot(...u); u.forEach((v, k) => (u[k] = v / n))
    const v = cross(w, u)
    const ring = (c, r) => Array.from({ length: sides }, (_, i) => {
      const t = ((i + 0.5) / sides) * 2 * PI
      return [0, 1, 2].map(k => c[k] + (u[k] * cos(t) + v[k] * sin(t)) * r)
    })
    const [lo, hi] = [ring(a, r), ring(b, r1)]
    for (let i = 0; i < sides; i++) {
      const j = (i + 1) % sides
      quad(m, lo[i], lo[j], hi[j], hi[i])
      if (i > 0 && j > 0) { face(m, hi[0], hi[i], hi[j]); face(m, lo[0], lo[j], lo[i]) }
    }
    return m
  }
  /** Bars end to end, each reaching a little into the next. */
  const run = (m, points, r, sides) => points.slice(1).forEach((p, i) => tube(m, points[i], p, r, sides))

  /**
   * A slab: an outline across x and z, or in another plane by `put`, with its
   * edges worn off by `bevel`. Outlines run round once, either way.
   */
  const slab = (m, ...rest) => outwards(m, () => slabFaces(m, ...rest))
  function slabFaces(m, outline, y0, y1, bevel, put = (a, b, h) => [a, h, b]) {
    const area = outline.reduce((t, p, i) => { const n = outline[(i + 1) % outline.length]; return t + p[0] * n[1] - n[0] * p[1] }, 0)
    const pts = area < 0 ? [...outline].reverse() : outline
    const inset = d => pts.map((p, i) => {
      const [a, c] = [pts[(i + pts.length - 1) % pts.length], pts[(i + 1) % pts.length]]
      const unit = (u, v) => { const l = hypot(v[0] - u[0], v[1] - u[1]) || 1; return [(v[0] - u[0]) / l, (v[1] - u[1]) / l] }
      const [e, f] = [unit(a, p), unit(p, c)]
      const n = [-(e[1] + f[1]), e[0] + f[0]]
      const k = d / max(0.5, (n[0] * -e[1] + n[1] * e[0]))
      return [p[0] + n[0] * k, p[1] + n[1] * k]
    })
    const levels = bevel ? [[y0, bevel], [y0 + bevel, 0], [y1 - bevel, 0], [y1, bevel]] : [[y0, 0], [y1, 0]]
    const rings = levels.map(([h, d]) => (d ? inset(d) : pts).map(([a, b]) => put(a, b, h)))
    for (let k = 0; k + 1 < rings.length; k++)
      for (let i = 0; i < pts.length; i++) {
        const j = (i + 1) % pts.length
        quad(m, rings[k][i], rings[k][j], rings[k + 1][j], rings[k + 1][i])
      }
    const flat = bevel ? inset(bevel) : pts
    for (const [i, j, k] of earClip(flat)) {
      face(m, rings.at(-1)[i], rings.at(-1)[j], rings.at(-1)[k])
      face(m, rings[0][k], rings[0][j], rings[0][i])
    }
    return m
  }
  const across = (a, b, h) => [h, b, a] // an outline in z and y, thick along x
  const facing = (a, b, h) => [a, b, h] // an outline in x and y, thick along z
  /** A rectangle with round corners. */
  function rect(x0, z0, x1, z1, r = 0, seg = 0) {
    if (!r || !seg) return [[x0, z0], [x1, z0], [x1, z1], [x0, z1]]
    return [[x1 - r, z1 - r, 0], [x0 + r, z1 - r, 1], [x0 + r, z0 + r, 2], [x1 - r, z0 + r, 3]].flatMap(([x, z, k]) =>
      Array.from({ length: seg + 1 }, (_, i) => { const t = (k + i / seg) * PI / 2; return [x + cos(t) * r, z + sin(t) * r] }))
  }
  const board = (m, q, [x0, y0, z0], [x1, y1, z1]) => slab(m, rect(x0, z0, x1, z1), y0, y1, min(q.bevel, (y1 - y0) / 3))
  /** Turn what `make` adds to `m` about the y axis and move it. */
  function set(parts, make, { turn = 0, at = [0, 0, 0] }) {
    const own = roles()
    make(own)
    const [c, s] = [cos(turn), sin(turn)]
    for (const [role, part] of Object.entries(own)) {
      const to = parts[role]
      const base = to.position.length / 3
      for (let i = 0; i < part.position.length; i += 3) {
        const [x, y, z] = part.position.slice(i, i + 3)
        const [a, b, d] = part.normal.slice(i, i + 3)
        to.position.push(x * c + z * s + at[0], y + at[1], -x * s + z * c + at[2])
        to.normal.push(a * c + d * s, b, -a * s + d * c)
      }
      to.index.push(...part.index.map(i => i + base))
    }
  }

  // ─── Seating ───────────────────────────────────────────────────────────────

  /** A stacking chair looking at -z, on four slim legs, its back a curved band. */
  function chair(p, q) {
    slab(p.seat, rect(-0.21, -0.2, 0.21, 0.2, q.near ? 0.06 : 0, 1), 0.43, 0.46, 0)
    if (!q.near) {
      slab(p.seat, rect(-0.2, 0.17, 0.2, 0.2), 0.46, 0.82, 0)
      slab(p.steel, rect(-0.17, -0.16, 0.17, 0.16), 0, 0.43, 0)
      return
    }
    const back = q.near ? [[-0.2, 0.13], [-0.1, 0.2], [0.1, 0.2], [0.2, 0.13]] : []
    slab(p.seat, [...back, ...back.map(([x, z]) => [x * 1.06, z + 0.022]).reverse()], 0.62, 0.82, 0)
    for (const x of [-1, 1]) {
      tube(p.steel, [x * 0.2, 0, -0.2], [x * 0.17, 0.44, -0.16], 0.012, 3)
      tube(p.steel, [x * 0.21, 0, 0.23], [x * 0.17, 0.66, 0.16], 0.012, 3)
    }
  }
  function table(p, q) {
    const sides = q.near ? 14 : 6
    turned(p.tabletop, sides, q.near ? [[0, 0.715], [0.335, 0.715], [0.35, 0.728], [0.335, 0.742], [0, 0.742]] : [[0, 0.71], [0.35, 0.71], [0.35, 0.742], [0, 0.742]])
    tube(p.steel, [0, 0.02, 0], [0, 0.715, 0], q.near ? 0.03 : 0.04, q.near ? 6 : 3)
    if (q.near) turned(p.steel, 10, [[0, 0], [0.21, 0], [0.2, 0.02], [0.03, 0.045], [0, 0.045]])
  }
  const cafe = chairs => model((p, q) => {
    table(p, q)
    // Pulled out a little unevenly, as people leave them.
    for (let i = 0; i < chairs; i++) {
      const a = (i / chairs) * 2 * PI + PI / 2 + [0.05, -0.09, 0.07, -0.04][i]
      const r = 0.6 + [0.02, 0.07, 0, 0.05][i]
      set(p, o => chair(o, q), { turn: a + PI / 2, at: [cos(a) * r, 0, -sin(a) * r] })
    }
  })
  const parasol = model((p, q) => {
    const sides = 8
    const [r, edge, top] = [1.35, 2.1, 2.58]
    // The cloth: ribs hold the corners out, the seams between them sag.
    turned(p.canvas, sides, q.near
      ? [[0, top], [0.2, top - 0.05], [0.75, top - 0.23], [r, edge], [r + 0.005, edge - 0.13], [r - 0.02, edge - 0.13], [r - 0.03, edge - 0.03], [0.75, top - 0.26], [0, top - 0.06]]
      : [[0, top], [r, edge], [r, edge - 0.12], [0, top - 0.1]])
    tube(p.steel, [0, 0.03, 0], [0, top - 0.05, 0], q.near ? 0.024 : 0.035, q.near ? 6 : 3)
    if (!q.near) return
    turned(p.steel, 10, [[0, 0], [0.25, 0], [0.25, 0.05], [0.22, 0.07], [0.045, 0.08], [0.04, 0.3], [0, 0.3]])
    turned(p.canvas, 6, [[0, top - 0.01], [0.05, top], [0.035, top + 0.05], [0, top + 0.07]])
    for (let i = 0; i < 4; i++) {
      const a = (i / 4) * 2 * PI
      tube(p.steel, [0.03 * cos(a), 1.95, 0.03 * sin(a)], [0.72 * cos(a), top - 0.265, 0.72 * sin(a)], 0.009, 3)
    }
  })

  // ─── Playground ────────────────────────────────────────────────────────────

  /** A chute from (0, h, 0) down towards -z, `w` wide, with raised sides. */
  function chute(m, q, h, w) {
    // Bed heights along z: a level start, the fall, and a curve to the run-out.
    const fall = (h - 0.3) / 0.76
    const line = q.near
      ? [[0.05, h], [-0.16, h - 0.01], [-0.34, h - 0.1], [-0.16 - fall + 0.12, 0.42], [-0.16 - fall - 0.12, 0.29], [-0.16 - fall - 0.52, 0.25]]
      : [[0.05, h], [-0.16, h - 0.01], [-0.16 - fall, 0.32], [-0.16 - fall - 0.52, 0.25]]
    const side = up => [...line.map(([z, y]) => [z, y + up]), ...[...line].reverse().map(([z, y]) => [z, y - 0.05])]
    slab(m, side(0), -w / 2, w / 2, 0, across)
    for (const s of [-1, 1]) slab(m, side(q.near ? 0.17 : 0.15), s * (w / 2 + 0.02) - 0.022, s * (w / 2 + 0.02) + 0.022, q.near && !q.lean ? 0.01 : 0, across)
  }
  /** Rungs between two stiles leaning back from (0, h, 0) towards +z. */
  function ladder(p, q, h, w, reach) {
    const rise = 0.55
    for (const s of [-1, 1]) {
      const foot = [s * w / 2, 0, reach]
      tube(p['play-blue'], foot, [s * w / 2, h + (q.near ? rise : 0.2), -0.02], q.near ? 0.026 : 0.035, q.near ? 5 : 3)
    }
    const n = q.near ? Math.round(h / 0.27) : 2
    for (let i = 1; i <= n; i++) {
      const t = i / (n + 0.4)
      const z = reach - (reach + 0.02) * (t * h) / (h + rise)
      tube(p['play-blue'], [-w / 2, t * h, z], [w / 2, t * h, z], q.near ? 0.018 : 0.03, 3)
    }
  }
  /** Posts, a deck and guards on the sides named. */
  function tower(p, q, { x = 0, z = 0, size = 1.1, h, top, guards, colour, window = true }) {
    const s = size / 2
    for (const [a, b] of [[-1, -1], [1, -1], [1, 1], [-1, 1]])
      tube(p['play-wood'], [x + a * s, 0, z + b * s], [x + a * s, top, z + b * s], 0.058, q.lean ? 5 : q.near ? 7 : 4)
    board(p['play-wood'], q, [x - s, h - 0.08, z - s], [x + s, h, z + s])
    for (const side of guards) {
      const along = side === 'n' || side === 's'
      const at = side === 'n' ? z - s : side === 's' ? z + s : side === 'w' ? x - s : x + s
      const [a, b] = along ? [x - s + 0.06, x + s - 0.06] : [z - s + 0.06, z + s - 0.06]
      const put = along ? facing : across
      if (!q.near) { slab(p[colour], rect(a, h + 0.1, b, h + 0.75), at - 0.02, at + 0.02, 0, put); continue }
      if (!window || side !== guards[0]) { slab(p[colour], rect(a, h + 0.1, b, h + 0.76, 0.09, 1), at - 0.02, at + 0.02, 0, put); continue }
      // The first has a round window, as two halves so its outline stays simple.
      const [m, y0, y1] = [(a + b) / 2, h + 0.1, h + 0.76]
      const c = (y0 + y1) / 2
      const arc = dir => Array.from({ length: 5 }, (_, i) => { const t = -PI / 2 + (i / 4) * PI; return [m + dir * cos(t) * 0.17, c + sin(t) * 0.17] })
      slab(p[colour], [[m, y0], [b, y0], [b, y1], [m, y1], ...arc(1).reverse()], at - 0.02, at + 0.02, 0, put)
      slab(p[colour], [[m, y0], ...arc(-1), [m, y1], [a, y1], [a, y0]], at - 0.02, at + 0.02, 0, put)
    }
  }
  /** A four-sided roof with a thick soft edge. */
  const roof = (m, ...rest) => outwards(m, () => roofFaces(m, ...rest))
  function roofFaces(m, q, x, z, r, y, rise) {
    const ring = (r, y) => [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([a, b]) => [x + a * r, y, z + b * r])
    const rings = q.near ? [ring(r - 0.05, y), ring(r, y + 0.035), ring(r - 0.02, y + 0.085), ring(0.1, y + rise)] : [ring(r, y), ring(r, y + 0.07), ring(0.05, y + rise)]
    for (let k = 0; k + 1 < rings.length; k++) for (let i = 0; i < 4; i++) quad(m, rings[k][(i + 1) % 4], rings[k][i], rings[k + 1][i], rings[k + 1][(i + 1) % 4])
    const [lo, hi] = [rings[0], rings.at(-1)]
    quad(m, hi[3], hi[2], hi[1], hi[0])
    quad(m, lo[0], lo[1], lo[2], lo[3])
  }

  // One tower under a roof, a slide in front and a ladder behind.
  const structureA = model((p, q) => {
    tower(p, q, { h: 1.2, top: 2.35, guards: ['w', 'e'], colour: 'play-green' })
    roof(p['play-red'], q, 0, 0, 0.78, 2.33, 0.62)
    set(p, o => chute(o['play-yellow'], q, 1.2, 0.5), { at: [0, 0, -0.52] })
    set(p, o => ladder(o, q, 1.2, 0.56, 0.5), { at: [0, 0, 0.56] })
  })
  // Two towers with a bridge between them: a high one with a slide, a low one with steps.
  const structureB = model((p, q) => {
    tower(p, q, { x: -1.5, h: 1.2, top: 2.35, guards: ['s', 'w'], colour: 'play-blue' })
    tower(p, q, { x: 1.5, h: 1.2, top: 2.05, guards: ['n', 'e'], colour: 'play-yellow', window: false })
    roof(p['play-green'], q, -1.5, 0, 0.78, 2.33, 0.62)
    board(p['play-wood'], q, [-0.95, 1.1, -0.4], [0.95, 1.16, 0.4])
    for (const z of [-0.44, 0.44]) for (const y of q.near ? [1.5, 1.85] : [1.85]) tube(p['play-blue'], [-0.98, y, z], [0.98, y, z], q.near ? 0.022 : 0.035, q.near ? 4 : 3)
    set(p, o => chute(o['play-red'], q, 1.2, 0.5), { at: [-1.5, 0, -0.52] })
    set(p, o => ladder(o, q, 1.2, 0.56, 0.5), { at: [1.5, 0, 0.56] })
  }, LEAN)
  // For the smallest: a low open deck, a short slide and three broad steps.
  const structureC = model((p, q) => {
    tower(p, q, { h: 0.9, top: 1.72, guards: ['e', 's'], colour: 'play-yellow' })
    set(p, o => chute(o['play-blue'], q, 0.9, 0.5), { at: [0, 0, -0.52] })
    for (let i = 0; i < (q.near ? 3 : 1); i++) {
      const [y, x] = q.near ? [0.225 * (3 - i), -0.6 - i * 0.24] : [0.45, -0.72]
      board(p['play-wood'], q, [x - 0.24, y - 0.06, -0.42], [x, y, 0.42])
    }
    for (const z of [-0.45, 0.45]) slab(p['play-red'], [[-0.55, 0.9], [-1.32, 0.1], [-1.32, 0], [-1.12, 0], [-0.55, 0.62]], z - 0.025, z + 0.025, q.near ? 0.01 : 0, facing)
    // A bubble window's rail over the way in.
    if (q.near) tube(p['play-red'], [-0.55, 1.66, -0.5], [-0.55, 1.66, 0.5], 0.025, 5)
  }, LEAN)

  const swing = model((p, q) => {
    const [half, h] = [1.6, 2.3]
    const pipe = q.near ? 8 : 4
    tube(p['play-blue'], [-half - 0.1, h, 0], [half + 0.1, h, 0], 0.05, pipe)
    for (const x of [-half, half]) for (const z of [-0.85, 0.85]) tube(p['play-blue'], [x * 1.08, 0, z], [x, h, 0], 0.045, pipe)
    if (q.near) for (const x of [-half, half]) tube(p['play-blue'], [x * 1.045, 1.05, -0.47], [x * 1.045, 1.05, 0.47], 0.028, 5)
    for (const [x, sway] of [[-0.72, 0.1], [0.72, -0.04]]) {
      for (const s of [-1, 1]) tube(p.steel, [x + s * 0.21, h - 0.04, 0], [x + s * 0.2, 0.47, sway], q.near ? 0.011 : 0.016, 3)
      // The seat is a belt, a little hollow in the middle.
      const seat = q.near ? [[-0.22, 0.5], [-0.12, 0.45], [0.12, 0.45], [0.22, 0.5], [0.22, 0.465], [0.12, 0.415], [-0.12, 0.415], [-0.22, 0.465]] : rect(-0.22, 0.43, 0.22, 0.47)
      slab(p['play-red'], seat.map(([a, y]) => [a + x, y]), sway - 0.09, sway + 0.09, 0, facing)
    }
  })
  const slide = model((p, q) => {
    const h = 1.6
    set(p, o => chute(o['play-yellow'], q, h, 0.5), { at: [0, 0, 0.6] })
    set(p, o => ladder(o, q, h, 0.54, 0.75), { at: [0, 0, 1.05] })
    board(p['play-wood'], q, [-0.27, h - 0.06, 0.6], [0.27, h, 1.06])
    for (const x of [-0.3, 0.3]) {
      tube(p['play-blue'], [x, 0, 0.62], [x, h + 0.02, 0.62], 0.028, q.near ? 5 : 3)
      if (q.near) run(p['play-blue'], [[x, h, 0.62], [x, h + 0.62, 0.7], [x, h + 0.62, 0.98], [x, h + 0.5, 1.04]], 0.024, 5)
      tube(p['play-blue'], [x * 0.93, 0, -0.62], [x * 0.93, 0.62, -0.58], 0.024, 3)
    }
  })

  /** Points and bars of half a ball of triangles, its foot on the ground. */
  function dome(m, r, n, thick, sides) {
    const rings = n === 3 ? [[10, 0], [10, 0.33], [5, 0.72], [1, 1]] : [[6, 0], [3, 0.62], [1, 1]]
    const points = rings.map(([count, up], k) => Array.from({ length: count }, (_, i) => {
      const a = ((i + (k % 2 ? 0.5 : 0)) / count) * 2 * PI
      const flat = Math.sqrt(1 - up * up)
      return [cos(a) * r * flat, up * r + thick, sin(a) * r * flat]
    }))
    const near = (p, all, count) => [...all].sort((a, b) => hypot(...a.map((v, k) => v - p[k])) - hypot(...b.map((v, k) => v - p[k]))).slice(0, count)
    points.forEach((ring, k) => {
      if (ring.length > 1) ring.forEach((p, i) => tube(m, p, ring[(i + 1) % ring.length], thick, sides))
      if (!k) return
      // Each point of a wider ring hangs from the one or two nearest above it.
      for (const p of points[k - 1]) for (const up of near(p, ring, ring.length === 1 ? 1 : 2)) tube(m, p, up, thick, sides)
    })
  }
  const climber = model((p, q) => {
    dome(p['play-red'], 1.5, q.near ? 3 : 2, q.near ? 0.026 : 0.04, 3)
    if (!q.near) return
    // Its joints, where hands and feet go.
    turned(p['play-yellow'], 8, [[0, 1.5], [0.09, 1.52], [0.09, 1.56], [0, 1.58]])
  })

  const seesaw = model((p, q) => {
    const [half, h, tilt] = [1.5, 0.56, 0.2]
    const at = (z, y) => [z * cos(tilt) - y * sin(tilt), h + z * sin(tilt) + y * cos(tilt)]
    const bar = (z0, z1, y0, y1) => [at(z0, y0), at(z1, y0), at(z1, y1), at(z0, y1)]
    slab(p['play-yellow'], bar(-half, half, -0.05, 0.05), -0.055, 0.055, q.near ? 0.015 : 0, across)
    for (const s of [-1, 1]) {
      const [lo, hi] = [min(s * 1.12, s * 1.48), max(s * 1.12, s * 1.48)]
      slab(p['play-red'], bar(lo, hi, 0.052, 0.09), -0.13, 0.13, q.near ? 0.012 : 0, across)
      const [z, y] = at(s * 1.0, 0.05)
      const [z1, y1] = at(s * 1.0, 0.3)
      if (q.near) {
        tube(p.steel, [0, y, z], [0, y1, z1], 0.018, 5)
        tube(p.steel, [-0.17, y1, z1], [0.17, y1, z1], 0.016, 5)
        // Half a tyre under each end softens the landing.
        const [bz] = at(s * 1.35, 0)
        slab(p.rubber, Array.from({ length: 7 }, (_, i) => [bz + cos((i / 6) * PI) * 0.16, sin((i / 6) * PI) * 0.15]), -0.08, 0.08, 0.015, across)
      }
    }
    for (const x of [-0.1, 0.1]) slab(p['play-blue'], [[-0.26, 0], [0.26, 0], [0.06, h + 0.09], [-0.06, h + 0.09]], x - 0.025, x + 0.025, q.near ? 0.01 : 0, across)
    if (q.near) tube(p.steel, [-0.15, h, 0], [0.15, h, 0], 0.03, 6)
  })

  const roundabout = model((p, q) => {
    turned(p['play-green'], q.round, q.near ? [[0, 0.06], [0.82, 0.06], [0.9, 0.1], [0.9, 0.15], [0.87, 0.18], [0, 0.18]] : [[0, 0.06], [0.9, 0.06], [0.9, 0.18], [0, 0.18]])
    tube(p.steel, [0, 0, 0], [0, 0.86, 0], q.near ? 0.05 : 0.06, q.near ? 8 : 4)
    if (q.near) turned(p['play-red'], 10, [[0, 0.82], [0.17, 0.82], [0.19, 0.845], [0.17, 0.87], [0, 0.88]])
    for (let i = 0; i < 4; i++) {
      const a = (i / 4) * 2 * PI + PI / 4
      const on = (r, y) => [cos(a) * r, y, sin(a) * r]
      // A rail from the hub out over the edge and down to it.
      if (q.near) run(p['play-yellow'], [on(0.1, 0.8), on(0.62, 0.84), on(0.78, 0.72), on(0.8, 0.17)], 0.022, 5)
      else run(p['play-yellow'], [on(0.05, 0.82), on(0.76, 0.82), on(0.8, 0.17)], 0.035, 3)
    }
  })

  const sandpit = model((p, q) => {
    const [half, wide] = [1.5, 0.26]
    const inner = half - wide
    // Four boards mitred at the corners, on a low kerb.
    for (let i = 0; i < 4; i++)
      set(p, o => {
        slab(o['play-wood'], [[-half + 0.03, -half], [half - 0.03, -half], [half, -half + 0.03], [inner + 0.008, -inner], [-inner - 0.008, -inner], [-half, -half + 0.03]], 0.24, 0.3, q.near ? 0.014 : 0)
        slab(o['play-wood'], rect(-half + 0.09, -half + 0.05, half - 0.09, -inner - 0.05), 0, 0.238, 0)
      }, { turn: (i * PI) / 2 })
    if (!q.near) { slab(p.sand, rect(-inner - 0.04, -inner - 0.04, inner + 0.04, inner + 0.04), 0.02, 0.2, 0); return }
    // Sand, dug about in: a gentle uneven sheet, closed underneath.
    const n = 5
    const at = (i, j) => { const edge = i % n === 0 || j % n === 0; return [-inner - 0.04 + (i / n) * 2 * (inner + 0.04), 0.17 + (edge ? 0 : 0.055 * sin(i * 2.4 + j * 1.3) + 0.03), -inner - 0.04 + (j / n) * 2 * (inner + 0.04)] }
    outwards(p.sand, () => {
    for (let i = 0; i < n; i++) for (let j = 0; j < n; j++) quad(p.sand, at(i, j), at(i, j + 1), at(i + 1, j + 1), at(i + 1, j))
    const foot = (i, j) => { const [x, , z] = at(i, j); return [x, 0.02, z] }
    const rim = [...Array(n).keys()].flatMap(k => [[k, 0]]).concat([...Array(n).keys()].map(k => [n, k]), [...Array(n).keys()].map(k => [n - k, n]), [...Array(n).keys()].map(k => [0, n - k]))
    rim.forEach((a, k) => { const b = rim[(k + 1) % rim.length]; quad(p.sand, at(...a), at(...b), foot(...b), foot(...a)) })
    for (let k = 1; k + 1 < rim.length; k++) face(p.sand, foot(...rim[0]), foot(...rim[k]), foot(...rim[k + 1]))
    })
    // A bucket somebody left.
    set(p, o => turned(o['play-red'], 9, [[0, 0.2], [0.075, 0.2], [0.105, 0.4], [0.115, 0.405], [0.1, 0.42], [0.09, 0.4], [0, 0.37]]), { at: [0.55, 0, 0.4] })
  })

  // A duck on a coil spring, looking at -z.
  const rider = model((p, q) => {
    const body = q.near
      ? [[0.4, 0.62], [0.33, 0.5], [0.16, 0.41], [-0.08, 0.4], [-0.25, 0.47], [-0.31, 0.58], [-0.29, 0.7], [-0.36, 0.76], [-0.38, 0.86], [-0.32, 0.95], [-0.21, 0.97], [-0.12, 0.9], [-0.1, 0.79], [-0.05, 0.68], [0.08, 0.63], [0.22, 0.65], [0.34, 0.72], [0.44, 0.75]]
      : [[0.42, 0.72], [0.16, 0.41], [-0.25, 0.47], [-0.37, 0.8], [-0.21, 0.97], [-0.05, 0.66]]
    for (const s of q.near ? [-1, 1] : [0]) slab(p['play-yellow'], body, q.near ? s * 0.1 - 0.018 : -0.11, q.near ? s * 0.1 + 0.018 : 0.11, q.near ? 0.012 : 0, across)
    if (!q.near) { tube(p.steel, [0, 0, 0], [0, 0.42, 0], 0.09, 5); return }
    board(p['play-red'], q, [-0.14, 0.62, -0.02], [0.14, 0.66, 0.26])
    board(p['play-red'], q, [-0.24, 0.42, -0.14], [0.24, 0.45, 0.0])
    tube(p.steel, [-0.24, 0.8, -0.2], [0.24, 0.8, -0.2], 0.017, 5)
    // Its bill reaches past both sides, so it reads from any angle.
    slab(p['play-red'], [[-0.355, 0.86], [-0.355, 0.8], [-0.5, 0.79], [-0.52, 0.81]], -0.07, 0.07, 0.01, across)
    const turns = 4
    const steps = turns * 5
    const coil = Array.from({ length: steps + 1 }, (_, i) => { const a = (i / 5) * 2 * PI; return [cos(a) * 0.085, 0.05 + (i / steps) * 0.36, sin(a) * 0.085] })
    run(p.steel, coil, 0.017, 3)
    turned(p.steel, 10, [[0, 0], [0.16, 0], [0.16, 0.03], [0.14, 0.045], [0, 0.045]])
  })

  return {
    'cafe-table-2': cafe(2),
    'cafe-table-4': cafe(4),
    parasol,
    'play-structure-a': structureA,
    'play-structure-b': structureB,
    'play-structure-c': structureC,
    'play-swing': swing,
    'play-slide': slide,
    'play-climber': climber,
    'play-seesaw': seesaw,
    'play-roundabout': roundabout,
    'play-sandpit': sandpit,
    'play-rider': rider,
  }
}

/** Calm versions of playground and café colours, sRGB. */
export const PLAY_COLOR = {
  tabletop: [0.8, 0.72, 0.6, 1],
  seat: [0.47, 0.55, 0.52, 1],
  canvas: [0.93, 0.88, 0.78, 1],
  'play-wood': [0.76, 0.64, 0.49, 1],
  'play-red': [0.8, 0.52, 0.43, 1],
  'play-blue': [0.48, 0.62, 0.71, 1],
  'play-yellow': [0.89, 0.77, 0.52, 1],
  'play-green': [0.58, 0.69, 0.55, 1],
  sand: [0.9, 0.83, 0.68, 1],
  rubber: [0.34, 0.35, 0.36, 1],
}
