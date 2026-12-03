/**
 * The 3D object pipeline: the models the build script writes, the reader that
 * takes them apart again, and the rules that turn a feature into an instance.
 *
 * The GLB round-trip is the valuable half. Both ends are ours, so nothing else
 * would catch the two drifting apart — and a model read with the wrong stride
 * or the wrong component type does not fail, it draws a tangle.
 */
import { describe, test, expect } from 'vitest'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
import { parseGlb } from './glb.mjs'
import { TREE_FAMILIES, TREE_MODELS } from '@/lib/map-objects/kinds/trees'
import { FURNITURE_MODELS } from '@/lib/map-objects/kinds/furniture'
import { SPORT_MODELS } from '@/lib/map-objects/kinds/sports'
import { HUNG_MODELS, LINE_MODELS } from '@/lib/map-objects/kinds/lines'
import { CONDUCTORS, POWER_MODELS } from '@/lib/map-objects/kinds/power'
import { AREA_MODELS } from '@/lib/map-objects/kinds/areas'
import { SOLAR_MODELS } from '@/lib/map-objects/kinds/solar'
import { GOLF_MODELS } from '@/lib/map-objects/kinds/golf'
import { CATALOGUE_MODELS, OBJECT_MODELS, OBJECT_SOLID } from './object-catalogue'
import { objectPalette } from './object-palette'
import { FAR_SUFFIX, nearOf } from './object-models'
import { FRONT_FACE } from './object-layer'
import { MODELS, load } from '@/test/fixtures/map-objects/models'

const ALL = Object.keys({ ...TREE_MODELS, ...FURNITURE_MODELS, ...SPORT_MODELS, ...GOLF_MODELS, ...LINE_MODELS, ...POWER_MODELS, ...AREA_MODELS, ...SOLAR_MODELS })

/** The roles a crown is made of. */
const CANOPY = new Set(['foliage', 'needles', 'frond', 'shrub', 'twigs', 'blossom'])

const triangles = (model: ReturnType<typeof load>) =>
  model.primitives.reduce((n, p) => n + p.index.length / 3, 0)

describe('models', () => {
  test('every file the manifest lists exists, and vice versa', () => {
    // The manifest is what the app fetches. A name in it with no file is a 404
    // that takes the whole layer down; a file missing from it is dead weight.
    for (const [name, url] of Object.entries(OBJECT_MODELS)) {
      expect(existsSync(resolve(MODELS, url.replace('/models/', ''))), name).toBe(true)
    }
    for (const name of ALL) expect(Object.keys(OBJECT_MODELS), name).toContain(name)
  })

  test('every model a catalogue entry names is in the manifest', () => {
    for (const name of Object.keys(CATALOGUE_MODELS))
      expect(Object.keys(OBJECT_MODELS), name).toContain(name)
  })

  test.each(ALL)('%s parses back out of its GLB', name => {
    const model = load(name)
    expect(model.primitives.length).toBeGreaterThan(0)
    for (const p of model.primitives) {
      expect(p.position.length % 3).toBe(0)
      expect(p.normal.length).toBe(p.position.length)
      expect(p.index.length % 3).toBe(0)
      // Every index has to address a vertex that exists, or the draw reads
      // past the buffer and the GL drops the whole call.
      const vertices = p.position.length / 3
      for (const i of p.index) expect(i).toBeLessThan(vertices)
    }
  })

  /**
   * A trunk is a trunk: not a plinth, and not a wire either.
   *
   * The vendored models are drawn to read at arm's length in a game, where a
   * chunky trunk is part of the look — one is nearly as wide as its own crown,
   * which seen from above is a brown post with a bush balanced on it. So the
   * build script puts a ceiling on it. Both bounds are here because only having
   * the upper one is how the first attempt went too far the other way and left
   * every crown floating on a stick.
   *
   * Measured near the ground, at the flare where the trunk meets it; the
   * shaft above comes out around half this.
   */
  test.each(Object.keys(TREE_MODELS))('%s stands on a trunk, not a plinth', name => {
    const model = load(name)
    const canopy = (material: string) => CANOPY.has(material)
    const reach = (matches: (material: string) => boolean, below = Infinity) => {
      let radius = 0
      for (const p of model.primitives) {
        if (!matches(p.material)) continue
        for (const v of p.index) {
          if (p.position[v * 3 + 1] > below) continue
          radius = Math.max(radius, Math.hypot(p.position[v * 3], p.position[v * 3 + 2]))
        }
      }
      return radius
    }
    let crownBottom = Infinity
    for (const p of model.primitives) {
      if (!canopy(p.material)) continue
      for (const v of p.index) crownBottom = Math.min(crownBottom, p.position[v * 3 + 1])
    }
    const crown = reach(canopy)
    // Near the ground, below any limbs reaching out under the crown.
    const trunk = reach(m => m === 'bark' || m === 'palm-bark', Math.min(crownBottom, 0.3))
    expect(crown).toBeGreaterThan(0)
    const ratio = trunk / crown
    const label = `${name} trunk is ${(ratio * 100).toFixed(0)}% of its crown`
    expect(ratio, label).toBeLessThanOrEqual(0.32)
    expect(ratio, label).toBeGreaterThan(0.12)
  })

  /**
   * A model the manifest calls solid really is one — because that flag is the
   * layer's licence to cull its back faces, and culling anything else is what
   * the flag exists to prevent.
   *
   * Culling has to happen somewhere: in the plan view the depth buffer cannot
   * separate the front of a crown from its back, and letting a back face win a
   * fragment shades it by the opposite normal, so the tree breaks into light
   * and dark wedges that crawl as the camera moves. But cull a mesh that is not
   * a solid and it comes apart instead — an unpaired edge is a hole to see
   * through, and a triangle wound against its neighbours faces backwards and
   * vanishes. Both look like the very thing culling was meant to cure.
   *
   * Three conditions, and the flag has to mean all three: every edge shared by
   * exactly two triangles, no two of them traversing it the same way round, and
   * the whole enclosing a positive volume rather than being inside out. That
   * last one is not hypothetical — the far-LOD proxies were built inside out by
   * their own generator and every distant tree was drawn from the inside.
   */
  test.each(Object.keys(OBJECT_SOLID))('%s matches what the manifest claims of it', name => {
    let paired = true
    let consistent = true
    let volume = 0
    for (const primitive of load(name).primitives) {
      // Welded by position: a corner split for its normals is one point here,
      // or every shading seam would read as a hole.
      const ids = new Map<string, number>()
      const id = (v: number) => {
        const key = [0, 1, 2].map(c => primitive.position[v * 3 + c].toFixed(5)).join(',')
        if (!ids.has(key)) ids.set(key, ids.size)
        return ids.get(key)!
      }
      const at = (v: number) => [0, 1, 2].map(c => primitive.position[v * 3 + c])
      const uses = new Map<string, number>()
      const directed = new Set<string>()
      for (let i = 0; i < primitive.index.length; i += 3) {
        const raw = [primitive.index[i], primitive.index[i + 1], primitive.index[i + 2]]
        const [a, b, c] = raw.map(at)
        volume +=
          (a[0] * (b[1] * c[2] - b[2] * c[1]) -
            a[1] * (b[0] * c[2] - b[2] * c[0]) +
            a[2] * (b[0] * c[1] - b[1] * c[0])) / 6
        const [u, v, w] = raw.map(id)
        for (const [x, y] of [[u, v], [v, w], [w, u]]) {
          const key = x < y ? `${x}_${y}` : `${y}_${x}`
          uses.set(key, (uses.get(key) ?? 0) + 1)
          if (directed.has(`${x}>${y}`)) consistent = false
          directed.add(`${x}>${y}`)
        }
      }
      if ([...uses.values()].some(n => n !== 2)) paired = false
    }
    const solid = paired && consistent && volume > 0
    expect(solid, `${name}: paired=${paired} consistent=${consistent} volume=${volume.toFixed(4)}`)
      .toBe(OBJECT_SOLID[name])
  })

  /**
   * A solid's outward faces reach the screen wound the way `FRONT_FACE` says.
   *
   * The test above settles which way a model is wound in its own space, and
   * that is the half everyone checks. This is the other half, and it is the
   * one that decides whether culling keeps the near surface or the far one:
   * the map's frame runs y south while the framebuffer's runs y up, so the
   * projection mirrors the plane and a model wound outwards arrives wound the
   * other way. Match `frontFace` to the model rather than to the map and every
   * solid is drawn from the inside — it keeps its silhouette and loses its
   * lighting, which reads as normals pointing the wrong way.
   */
  test.each(Object.keys(OBJECT_SOLID).filter(name => OBJECT_SOLID[name]))(
    '%s presents its outward faces as FRONT_FACE claims',
    name => {
      let tested = 0
      const model = load(name)
      const upOf = (p: (typeof model.primitives)[number], i: number) =>
        [0, 1, 2].reduce((sum, k) => sum + p.normal[p.index[i + k] * 3 + 1], 0) / 3
      let steepest = -1
      for (const p of model.primitives) for (let i = 0; i < p.index.length; i += 3) steepest = Math.max(steepest, upOf(p, i))
      // A cone or a lumpy crown never faces straight up; its most upward faces stand in.
      const floor = Math.min(0.9, steepest - 0.05)
      for (const primitive of model.primitives) {
        for (let i = 0; i < primitive.index.length; i += 3) {
          const triangle = [primitive.index[i], primitive.index[i + 1], primitive.index[i + 2]]
          // Only the faces a plan view can see. Those are the ones that have to
          // survive the cull, so they are the ones worth asking about.
          if (upOf(primitive, i) < floor) continue
          const screen = triangle.map(v => {
            const [x, y, z] = [0, 1, 2].map(c => primitive.position[v * 3 + c])
            // Model space to the map's, mirroring the swap in `VS`, and then to
            // the screen of a camera looking straight down: x east is x to the
            // right, and y south is y down, which the framebuffer's y up flips.
            const [east, south] = [x, -z]
            return [east, -south]
          })
          const area =
            (screen[1][0] - screen[0][0]) * (screen[2][1] - screen[0][1]) -
            (screen[1][1] - screen[0][1]) * (screen[2][0] - screen[0][0])
          if (Math.abs(area) < 1e-9) continue
          expect(area > 0 ? 'ccw' : 'cw', `${name} triangle ${i / 3}`).toBe(FRONT_FACE)
          tested++
        }
      }
      // Otherwise a model with nothing facing upwards passes by testing nothing.
      expect(tested, `${name} has no upward face to check`).toBeGreaterThan(0)
    },
  )

  /** Most of them should be, or the plan view is still shattering. */
  test('the great majority of models are solid', () => {
    const solid = Object.values(OBJECT_SOLID).filter(Boolean).length
    expect(solid / Object.keys(OBJECT_SOLID).length).toBeGreaterThan(0.8)
  })

  /**
   * The layer's only per-instance transform is a height in metres and a
   * lateral scale, which is only correct if the model is exactly one unit tall
   * standing on its own origin, so this is really a test that the build
   * script's normalisation ran.
   */
  test.each(ALL)('%s is a unit tall, based at the origin', name => {
    const model = load(name)
    // glTF is Y-up; the layer swaps to Z-up on the way into the shader.
    if ([...HUNG_MODELS, ...CONDUCTORS, ...Object.keys(SOLAR_MODELS)].includes(name)) {
      expect(model.min[1]).toBeGreaterThan(0)
      expect(model.max[1]).toBeLessThanOrEqual(1.0001)
    } else {
      expect(model.min[1]).toBeCloseTo(0, 4)
      expect(model.max[1]).toBeCloseTo(1, 3)
    }
    // Centred, so a heading rotates it about itself rather than swinging it.
    expect(Math.abs(model.min[0] + model.max[0])).toBeLessThan(0.02)
    expect(Math.abs(model.min[2] + model.max[2])).toBeLessThan(0.02)
  })

  test.each(ALL)('%s carries roles rather than baked colours', name => {
    // The role is what lets the layer retint per flavor. Written as the
    // material name, since glTF has no field for it.
    for (const p of load(name).primitives) expect(Object.keys(objectPalette('light')), `${name}: ${p.material}`).toContain(p.material)
  })

  /**
   * A far variant only exists where it is actually cheaper. The fitted proxies
   * have a fixed tessellation, so a 24-triangle bin comes out heavier as a
   * proxy than as itself — the build skips those, and the layer keeps drawing
   * the near model at every distance.
   */
  test.each(ALL)('%s is never stood in for by something more expensive', name => {
    const near = triangles(load(name))
    const present = `${name}${FAR_SUFFIX}` in OBJECT_MODELS
    if (!present) {
      expect(near).toBeLessThanOrEqual(96)
      return
    }
    const far = triangles(load(`${name}${FAR_SUFFIX}`))
    expect(far).toBeLessThan(near)
    expect(far).toBeLessThanOrEqual(96)
  })

  /**
   * A stand-in may not be bigger than the thing it stands in for.
   *
   * glTF lets several primitives share one vertex buffer and differ only by
   * their indices, which is what many exporters do — so a part's position
   * array spans the whole model, and measuring it directly gave every trunk the
   * bounds of its own canopy. Distant trees came out wrapped in a brown crate
   * as tall and as wide as the tree.
   */
  test.each(ALL)('%s: the far model fits inside the near one', name => {
    if (!(`${name}${FAR_SUFFIX}` in OBJECT_MODELS)) return
    const near = load(name)
    const far = load(`${name}${FAR_SUFFIX}`)

    const extent = (model: ReturnType<typeof load>, role: string) => {
      const part = model.primitives.find(p => p.material === role)
      if (!part) return null
      let radius = 0
      let top = -Infinity
      let bottom = Infinity
      for (let i = 0; i < part.position.length; i += 3) {
        radius = Math.max(radius, Math.hypot(part.position[i], part.position[i + 2]))
        top = Math.max(top, part.position[i + 1])
        bottom = Math.min(bottom, part.position[i + 1])
      }
      return { radius, top, bottom }
    }

    for (const role of new Set(far.primitives.map(p => p.material))) {
      const a = extent(near, role)!
      const b = extent(far, role)!
      // A hair of tolerance for the proxy's own faceting, and no more.
      expect(b.radius, `${name} ${role} radius`).toBeLessThanOrEqual(a.radius * 1.05 + 0.01)
      expect(b.top, `${name} ${role} top`).toBeLessThanOrEqual(a.top + 0.01)
      expect(b.bottom, `${name} ${role} bottom`).toBeGreaterThanOrEqual(a.bottom - 0.01)
    }
  })

  /**
   * A far model keeps its near model's silhouette, so the switch between them
   * is a drop in detail and not a change of tree.
   *
   * The test above only bounds the far model from outside, which a lozenge
   * passes: palms had no far model of their own, so each was stood in for by a
   * ball on a straight post — as wide as its fronds, but round where they
   * spread and upright where the trunk leaned. Three things pin that down: the
   * crown reaches as far, hangs as low, and sits on a trunk that leans the same.
   */
  test.each(Object.keys(TREE_MODELS))('%s keeps its silhouette at the far LOD', name => {
    expect(OBJECT_MODELS, `${name} has no far model`).toHaveProperty(`${name}${FAR_SUFFIX}`)
    const shape = (model: ReturnType<typeof load>) => {
      let reach = 0
      let bottom = Infinity
      let top = -Infinity
      // Where the trunk ends, measured as the centre of its highest vertices.
      let trunkTop = -Infinity
      for (const p of model.primitives)
        for (let i = 0; i < p.position.length; i += 3) {
          const [x, y, z] = [p.position[i], p.position[i + 1], p.position[i + 2]]
          if (CANOPY.has(p.material)) {
            reach = Math.max(reach, Math.hypot(x, z))
            bottom = Math.min(bottom, y)
            top = Math.max(top, y)
          } else trunkTop = Math.max(trunkTop, y)
        }
      let lean = 0
      let n = 0
      for (const p of model.primitives) {
        if (CANOPY.has(p.material)) continue
        for (let i = 0; i < p.position.length; i += 3)
          if (p.position[i + 1] > trunkTop - 0.01) {
            lean += p.position[i]
            n++
          }
      }
      return { reach, bottom, top, lean: lean / n }
    }
    const near = shape(load(name))
    const far = shape(load(`${name}${FAR_SUFFIX}`))
    expect(far.reach / near.reach, `${name} crown reach`).toBeGreaterThan(0.9)
    expect(Math.abs(far.bottom - near.bottom), `${name} crown bottom`).toBeLessThan(0.06)
    expect(Math.abs(far.top - near.top), `${name} crown top`).toBeLessThan(0.03)
    expect(Math.abs(far.lean - near.lean), `${name} trunk lean`).toBeLessThan(0.02)
  })

  /**
   * A distant palm is a star of fronds from above, not a disc.
   *
   * Seen from the map, a crown is its outline, and the outline is what told a
   * palm from a broadleaf tree: until palms had far models of their own, each
   * was stood in for by a lozenge fitted to its fronds, and every waterfront
   * in Florida turned into a row of lollipops past the first screenful.
   *
   * Measured by walking out from the crown's centre in every direction and
   * noting how far the foliage reaches. A disc reaches about as far whichever
   * way you go; a star reaches far along its fronds and hardly at all between
   * them. The lozenges scored 0.85 or more here.
   */
  const PALMS = [...new Set([...TREE_FAMILIES.palm, ...TREE_FAMILIES.fanPalm, ...TREE_FAMILIES.datePalm])]
  test.each(PALMS.map(name => `${name}${FAR_SUFFIX}`))('%s is a star from above', name => {
    const triangles: Array<Array<[number, number]>> = []
    for (const p of load(name).primitives) {
      if (p.material !== 'frond') continue
      for (let i = 0; i < p.index.length; i += 3)
        triangles.push([0, 1, 2].map(k => [p.position[p.index[i + k] * 3], p.position[p.index[i + k] * 3 + 2]] as [number, number]))
    }
    const xs = triangles.flat().map(([x]) => x)
    const zs = triangles.flat().map(([, z]) => z)
    const [cx, cz] = [(Math.min(...xs) + Math.max(...xs)) / 2, (Math.min(...zs) + Math.max(...zs)) / 2]
    const span = Math.max(Math.max(...xs) - Math.min(...xs), Math.max(...zs) - Math.min(...zs))
    const cross = (a: number[], b: number[], c: number[]) => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
    const covered = (x: number, z: number) =>
      triangles.some(([a, b, c]) => {
        const d = [cross(a, b, [x, z]), cross(b, c, [x, z]), cross(c, a, [x, z])]
        return !(d.some(v => v < 0) && d.some(v => v > 0))
      })
    const reach = Array.from({ length: 72 }, (_, k) => {
      const angle = (k / 72) * Math.PI * 2
      let furthest = 0
      for (let j = 1; j <= 80; j++) {
        const t = (j / 80) * span
        if (covered(cx + Math.cos(angle) * t, cz + Math.sin(angle) * t)) furthest = t
      }
      return furthest
    }).sort((a, b) => a - b)
    // The tenth percentile, so one frond pointing between two samples cannot pass a disc.
    const ratio = reach[Math.floor(reach.length * 0.1)] / reach[reach.length - 1]
    expect(ratio, `${name} reaches ${(ratio * 100).toFixed(0)}% as far between fronds as along them`).toBeLessThan(0.7)
  })

  test('a far model is sized as the model it stands in for', () => {
    expect(nearOf(`tree-palm-a${FAR_SUFFIX}`)).toBe('tree-palm-a')
    expect(nearOf('tree-palm-a')).toBe('tree-palm-a')
    // Only the suffix, not a name that happens to contain it.
    expect(nearOf('far-bench')).toBe('far-bench')
  })

  test.each(ALL)('%s has unit-length normals', name => {
    // Smoothing averages normals across faces, and an un-normalised average
    // shades as if the surface were darker rather than as if it were curved.
    for (const p of load(name).primitives)
      for (let i = 0; i < p.normal.length; i += 3)
        expect(Math.hypot(p.normal[i], p.normal[i + 1], p.normal[i + 2])).toBeCloseTo(1, 3)
  })

  /** Foliage is smoothed and bark is not; that is the whole point of roles. */
  test('canopies are smooth-shaded where trunks stay faceted', () => {
    const model = load(TREE_FAMILIES.broadleaf[0])
    const distinct = (role: string) => {
      const part = model.primitives.find(p => p.material === role)!
      const seen = new Set<string>()
      for (let i = 0; i < part.normal.length; i += 3)
        seen.add(`${part.normal[i].toFixed(2)},${part.normal[i + 1].toFixed(2)}`)
      return seen.size / (part.normal.length / 3)
    }
    // A flat-shaded mesh repeats one normal per face across its three corners;
    // a smoothed one gives almost every vertex its own.
    expect(distinct('foliage')).toBeGreaterThan(distinct('bark'))
  })

  test('a buffer that is not a GLB is rejected rather than half-read', () => {
    expect(() => parseGlb(new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8]).buffer)).toThrow()
  })
})
