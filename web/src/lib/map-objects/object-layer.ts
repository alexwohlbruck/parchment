/**
 * Repeated 3D objects: trees, and the street furniture beside them.
 *
 * The shape of the problem is instancing. A city block holds hundreds of street
 * trees and a viewport can hold thousands, so one draw call per tree is out;
 * what works is one model, uploaded once, drawn `N` times from a buffer of
 * per-object transforms (`drawElementsInstanced`, core in WebGL2). That is the
 * standard answer for scattered repeated geometry, and everything else here
 * follows from keeping it to a handful of draws:
 *
 *   roles      A primitive carries a role (`bark`, `foliage`, `metal`, …)
 *              rather than a colour, and the role is resolved to a colour by
 *              flavor at draw time. So the night map is a uniform change, not
 *              a second set of models.
 *   LOD        Every model has a cheap far variant. Objects beyond a screen
 *              distance are drawn with it, which is what lets the layer keep
 *              drawing trees out to the horizon instead of culling them.
 * The alternative, three.js behind MapLibre's `CustomLayerInterface`, is the
 * more commonly written one and would have cost ~150KB gzipped. It would also
 * have been a dead end for the native apps: MapLibre Native has no 3D model
 * support and its custom drawable layers are C++, so nothing written against a
 * JS scene graph ports. What does port is everything in this file that is not
 * GL — the models, the roles, and the tag rules that shape an instance.
 *
 * Precision is why positions are stored relative to an origin. Mercator world
 * coordinates run 0–1 across the planet, and float32 holds about seven digits,
 * which lands at roughly four metres of quantisation — visible as objects
 * snapping between positions as you pan. Subtracting a per-refresh origin and
 * folding it back into the matrix keeps the numbers small.
 *
 * Objects are read from the same vector source their flat form is drawn from,
 * so the two cannot disagree about what exists.
 */
import { styleLight } from '@/lib/map/lighting/style-light'
import { Births, GRACE_SECONDS, GROW_SECONDS } from './births'
import { sourceFeatureSteps } from '@/lib/map/rendering/source-features'
import { ghostBlend } from '@/lib/map/lighting/ghost-blend'
import { MercatorCoordinate, type OcclusionFrame } from 'maplibre-gl'
import type { GlbModel } from './glb.mjs'
import {
  PHASE_SPREAD,
  RAMP,
  STOPS,
  phaseOf,
  plantYear,
  rampAt,
  type Deciduous,
  type SeasonRamp,
} from './seasons'
import { GOLF_FLAG_MIN_PITCH as FLUTTER_MIN_PITCH } from '@/lib/map-style/detail-layers'
import {
  bindSun,
  lightAbout,
  SUN_SHADOW_UNIFORMS,
  type SunFrame,
} from '@/lib/map/lighting/sun-shadow'
import { liveBuildingShade } from '@/lib/map/lighting/building-shade'
import {
  billboardScale,
  bindLights,
  groundShare,
  LAMP_LIGHT_UNIFORMS,
  LightPools,
  type GroundLights,
} from '@/lib/map/lighting/lamp-light'
import { LazyProgram, type Uniforms } from '@/lib/map/rendering/gl-program'
import { followPaced, isFollowing, onViewSettled } from '@/lib/map/camera/view-settled'
import { IDENTITY_MATRIX } from '@/lib/map/rendering/matrix'
import {
  type ObjectPalette,
  type ObjectSourceSpec,
  type StandOn,
  type SurfaceAt,
  type Placed,
} from '@/lib/map-objects/object.types'
import {
  RAMPS_UNIT,
  GROW_RIPPLE_SECONDS,
  KEY_CELLS,
  VS,
  FS,
  OPAQUE_FS,
  FLUTTER,
  LAMPS,
  LAMP_GLOW,
  LOC,
  DEPTH_FS,
  SUN_VS,
} from '@/lib/map-objects/object-shaders'
import {
  mercatorPerPixel,
  project,
  groundPlane,
  groundSampler,
  selectNearest,
  unproject,
} from '@/lib/map-objects/object-projection'
import {
  FAR_SUFFIX,
  nearOf,
  OCCLUDING_HEIGHT,
  shadowModel,
  modelWidth,
  SHEER,
  modelLength,
  crownOcclusion,
} from '@/lib/map-objects/object-models'
import { translate } from '@/lib/map/rendering/matrix'

const NEAR_PIXELS = 850

/**
 * Below this zoom every object is drawn with its far model: a tree is a few
 * pixels across, and the near model's detail would be spent on nothing.
 */
const FAR_BELOW_ZOOM = 17

/**
 * How long a burst of source events has to go quiet before the scene is
 * rebuilt, and the longest a continuous burst may hold that off. Milliseconds.
 */
const SETTLE = 80

/** Fewest milliseconds between gathers while the camera is still moving. */
const MOVING_GATHER = 350
const AT_MOST = 300
/** A followed view regathers once it is within this share of its span of the gathered edge, or has zoomed this far. */
const FOLLOW_MARGIN = 0.1
const FOLLOW_ZOOM_SLACK = 0.25

/** Longest a gather holds the main thread before yielding to a frame, in milliseconds: a fraction of a frame while moving, half of one at rest, where plants may still be growing in. */
const SLICE = 3
const RESTING_SLICE = 8
/** Candidates placed, or features read, between checks of the slice clock. */
const STEP = 256
const FEATURE_STEP = 8

/** The sphere MapLibre projects onto, in metres. */

/** A birth for anything already whole, and a death for anything staying: finite, since GPUs disagree on infinities. */
const LONG_AGO = -1e6
const NEVER = 1e6

const FLUTTER_MS = 3000
const FLUTTER_FADE_IN_MS = 600
const FLUTTER_FADE_OUT_MS = 1000
/** A whole number of the shader's `sin(6t)` periods, so wrapping the clock never jumps. */
const FLUTTER_CLOCK_WRAP = 1200 * Math.PI

function flutterOf(role: string, position: Float32Array, far: boolean): [number, number, number] {
  const amplitude = far ? 0 : FLUTTER[role]
  if (!amplitude) return [0, 0, 1]
  let min = Infinity
  let max = -Infinity
  for (let i = 0; i < position.length; i += 3) {
    min = Math.min(min, position[i])
    max = Math.max(max, position[i])
  }
  return [amplitude, min, Math.max(max - min, 1e-4)]
}

/** Texels of the sun's map an object must stand taller than to cast into it. */
const SUN_MIN_TEXELS = 2

/**
 * Which way round an outward-facing triangle lands on screen.
 *
 * Clockwise, and that is not the usual answer. The map's frame is mirrored
 * against the screen's: mercator x runs east but y runs *south*, while the
 * framebuffer's y runs up, so the projection reflects the plane on the way to
 * the viewport. The glTF-to-map swap in `VS` is a rotation and so preserves
 * winding, which means a model authored counter-clockwise — every one of ours
 * is, and `map-objects.test.ts` holds them to it — arrives clockwise here.
 *
 * MapLibre's own 3D geometry meets the same rule from the other side: its
 * `fixWindingOrder` flips every fill-extrusion triangle to the winding that
 * comes out counter-clockwise on screen, and only then draws with
 * `frontFace(CCW)`. Nothing about `CCW` is inherent to the map; it is the
 * convention their geometry is normalised into, and ours is not.
 *
 * Getting it backwards is not a subtle defect: culling then keeps the far side
 * of every solid and throws away the surface facing the camera. The far side
 * carries normals pointing away, so the object is shaded by the wrong half of
 * itself and reads as inside-out — dark where the light is.
 */
export const FRONT_FACE: 'cw' | 'ccw' = 'cw'

function mixHash32(h: number): number {
  h = Math.imul(h ^ (h >>> 16), 0x85ebca6b)
  h = Math.imul(h ^ (h >>> 13), 0xc2b2ae35)
  return (h ^ (h >>> 16)) >>> 0
}

function hashString32(text: string): number {
  let h = 2166136261
  for (let i = 0; i < text.length; i++) {
    h = Math.imul(h ^ text.charCodeAt(i), 16777619)
  }
  return h >>> 0
}

function roleNeedsSeasonalCutout(ramps: Record<string, SeasonRamp>, role: string, year: number): boolean {
  const ramp = ramps[role]
  if (!ramp) return false
  for (let s = -2; s <= 2; s++) {
    if (rampAt(ramp, plantYear(year, s * 0.5 * PHASE_SPREAD)).leaf < 0.999) return true
  }
  return false
}

/** Least room under a deck, in metres, for an object that keeps `clear` of decks. */
const DECK_CLEARANCE = 3

type ModelBuffers = {
  /** Whether this model is a solid, and so safe to draw with back faces culled. */
  cullable: boolean
  /** The model's widest horizontal extent, in model units. */
  width: number
  /** The model's extent along x, in model units. */
  length: number
  primitives: Array<{
    position: WebGLBuffer
    normal: WebGLBuffer
    index: WebGLBuffer
    count: number
    indexType: number
    role: string
    color: [number, number, number]
    colorAlt: [number, number, number]
    /** Model-space y bounds and occlusion strength; see `u_occlusion`. */
    occlusion: [number, number, number]
    /** Amplitude, held x and run, in model units; amplitude 0 for a rigid part. See `FLUTTER`. */
    flutter: [number, number, number]
    /** The role's first row in the ramp texture, for the plants that change with the year; -1 for the rest. */
    rampRow: number
  }>
  /** Whether any part flutters, so a flag in view can start a flutter; see `startFlutter`. */
  flutters: boolean
}

type Batch = {
  model: string
  offset: Float32Array
  shape: Float32Array
  shade: Float32Array
  tint: Float32Array
  slope: Float32Array
  life: Float32Array
  count: number
  /** Whether any instance sets a `length`, which scales by this model's own length. */
  stretched: boolean
  /** Whether any instance in this batch was growing or leaving when arranged. */
  growing: boolean
  /** Metres each lamp's deck is over the ground, where any is. */
  raised?: Float32Array
  /** Its tallest instance, in mercator units, worked out when first cast into the sun's map. */
  tallest?: number
  /**
   * Uploaded on the first frame that draws this batch, and not again.
   *
   * The GPU buffers are created here rather than shared across batches because
   * a shared buffer has to be refilled before every batch, which meant a
   * `bufferData` per batch per frame for data that only changes when the view
   * does. GL is touched only inside `render`, so the arrays are built off the
   * render path and handed over here.
   */
  buffers: { offset: WebGLBuffer; shape: WebGLBuffer; shade: WebGLBuffer; tint: WebGLBuffer; slope: WebGLBuffer; life: WebGLBuffer } | null
  /** Its instances and one of a model's primitives pointed at the attributes, once, by primitive. */
  arrays?: Map<object, WebGLVertexArrayObject>
}

/** Default positions: a point feature stands where it is. */
function pointPositions(feature: any): Array<[number, number]> {
  const coords = feature.geometry?.coordinates
  return coords && typeof coords[0] === 'number' ? [[coords[0], coords[1]]] : []
}

/**
 * A MapLibre custom layer drawing one model per object, instanced.
 *
 * `renderingMode` is '3d' because these are solids that have to interleave with
 * the buildings in the depth buffer — a tree in front of a tower hides part of
 * it, and a tree behind one is hidden.
 */
export class ObjectLayer {
  id: string
  type = 'custom' as const
  renderingMode = '3d' as const

  private map: any
  /** `prefers-reduced-motion`; when it matches, fluttering parts hold still. */
  private stillness: MediaQueryList | null = null
  /** When the current flutter ends; 0 when none is running. */
  private flutterUntil = 0
  /** Cleared when a flutter starts and set again by a camera move, so one settle flutters once. */
  private flutterArmed = true
  private onIdle?: () => void
  private onMoveStart?: () => void
  private flutterTimer: ReturnType<typeof setTimeout> | 0 = 0
  private onStillness = () => this.stopFlutter()
  private program = new LazyProgram(VS, FS, [
    'u_matrix', 'u_light', 'u_ambient', 'u_color', 'u_color_alt', 'u_occlusion', 'u_flutter', 'u_time', 'u_now', 'u_lightUv', 'u_perMetre', 'u_lamp', 'u_ramps', 'u_rampRow', 'u_year', 'u_sheer',
    ...LAMP_LIGHT_UNIFORMS, 'u_sunLight', ...SUN_SHADOW_UNIFORMS, 'u_shadowAlpha', 'u_shadowColor'], 'objects', LOC)
  private opaqueProgram = new LazyProgram(VS, OPAQUE_FS, [
    'u_matrix', 'u_light', 'u_ambient', 'u_color', 'u_color_alt', 'u_occlusion', 'u_flutter', 'u_time', 'u_now', 'u_lightUv', 'u_perMetre', 'u_lamp', 'u_ramps', 'u_rampRow', 'u_year',
    ...LAMP_LIGHT_UNIFORMS, 'u_sunLight', ...SUN_SHADOW_UNIFORMS, 'u_shadowAlpha', 'u_shadowColor'], 'objects-opaque', LOC)
  private sunProgram = new LazyProgram(SUN_VS, DEPTH_FS, ['u_matrix'], 'objects', LOC)
  /** This frame's sun shadow map, handed over by the map's shading before this layer draws. */
  private sun: SunFrame | null = null
  private lights: GroundLights | null = null
  /** The lamps' pools on the ground and the glows round them, and the `arrangeVersion` they were built for. */
  private pools = new LightPools()
  private glows = new LightPools()
  private lampsVersion = -1
  private arrangeVersion = 0
  private lastCastHash = 0
  private lastCastCount = -1
  /** Each model's height in its own units, for leaving the small ones out of the sun's map. */
  private heights = new Map<string, number>()
  private models = new Map<string, ModelBuffers>()
  private farModel = new Map<string, string>()
  private batches: Batch[] = []
  private retired: Array<Record<string, WebGLBuffer>> = []
  private retiredArrays: WebGLVertexArrayObject[] = []
  private placed: Placed[] = []
  /** Each growing source's record of when its plants first appeared; see \`birth\`. */
  private births = new Map<ObjectSourceSpec, Births>()
  private leaveTimer: ReturnType<typeof setTimeout> | 0 = 0
  private epoch = performance.now()
  /** When the last plant growing in is done, on the layer's clock; until then every frame is drawn. */
  private growingUntil = 0
  private origin: [number, number, number] = [0, 0, 0]
  /** Zoom the current `placed` was gathered at; a change re-runs the gate. */
  private gatheredZoom = NaN
  /** The padded view the last gather covered: west, south, east, north. */
  private gatheredArea: [number, number, number, number] | null = null
  private gatheredAt = 0
  private needsGather = true
  private needsArrange = true
  private scheduled: ReturnType<typeof setTimeout> | 0 = 0
  private gathering: Iterator<void> | null = null
  private slice: ReturnType<typeof setTimeout> | 0 = 0
  private sliceFrame = 0
  private pendingSince = 0
  private onSourceData?: (event: { sourceId?: string }) => void
  private onMoveEnd?: () => void
  private stopSettled?: () => void
  /** Bumped whenever the drawn instances change, so the sun's shadow map is redrawn. */
  shadowVersion = 0

  constructor(
    private specs: ObjectSourceSpec[],
    private sources: Record<string, GlbModel>,
    private palette: ObjectPalette,
    options: {
      id?: string
      solid?: Record<string, boolean>
      standOn?: StandOn
      surfaceAt?: SurfaceAt
      /** The ground a landmark lays down over a point (its lawns and walkways), in the terrain's metres, or null; see `LandmarkLayer.standOn`. */
      landmarkAt?: SurfaceAt
      seasons?: { ramps: Record<string, SeasonRamp>; deciduous: Record<string, Deciduous>; year: number }
    } = {},
  ) {
    this.id = options.id ?? 'map-objects'
    if (options.seasons) {
      this.ramps = options.seasons.ramps
      this.deciduous = options.seasons.deciduous
      this.year = options.seasons.year
    }
    this.solid = options.solid ?? {}
    this.standOn = options.standOn
    this.surfaceAt = options.surfaceAt
    this.landmarkAt = options.landmarkAt
  }

  private standOn?: StandOn
  private surfaceAt?: SurfaceAt
  private landmarkAt?: SurfaceAt

  /** Stand every object again: the ground under some has changed, as when a landmark with lawns loads. */
  regather() {
    if (this.map) this.invalidate(true)
  }

  /** Place everything again, as when what it stands on has changed. */
  refresh() {
    if (this.map) this.invalidate(true)
  }

  /**
   * Which models may be drawn with back faces culled, by name.
   *
   * Defaults to none, which is the safe answer: culling a model that is not a
   * solid opens holes in it, where not culling one that is only costs the
   * triangles nobody sees.
   */
  private solid: Record<string, boolean>

  /**
   * Retint every role for the flavor, without touching a vertex.
   *
   * An object standing on the night map has to read as part of it: the same
   * green that looks like a tree against pale ground looks like a hole cut in a
   * dark one. Because colour lives in a uniform rather than in the model, this
   * is a single call and takes effect on the next frame.
   */
  /** Below 1 the objects draw see-through, as the buildings do over an indoor basement. */
  private opacity = 1

  setOpacity(opacity: number) {
    this.opacity = opacity
    this.map?.triggerRepaint?.()
  }

  /** Each leafy role's year, the deciduous models and their bare branches, and where the year stands, 0-1. */
  private ramps: Record<string, SeasonRamp> = {}
  private deciduous: Record<string, Deciduous> = {}
  private year = 0.5

  private rampTexture: WebGLTexture | null = null
  private rampsUploaded = false

  /** A role's first row in the ramp texture, in `ramps` order; -1 for a role without a year. */
  private rampRow(role: string): number {
    const index = Object.keys(this.ramps).indexOf(role)
    return index < 0 ? -1 : index * STOPS
  }

  /** Every role's ramp as one float texture, uploaded again when the ramps change. */
  private bindRamps(gl: WebGL2RenderingContext, u: Record<string, WebGLUniformLocation | null>) {
    gl.activeTexture(gl.TEXTURE0 + RAMPS_UNIT)
    if (!this.rampTexture) {
      this.rampTexture = gl.createTexture()
      this.rampsUploaded = false
    }
    gl.bindTexture(gl.TEXTURE_2D, this.rampTexture)
    if (!this.rampsUploaded) {
      const ramps = Object.values(this.ramps)
      const rows = Math.max(ramps.length, 1) * STOPS
      const data = new Float32Array(rows * RAMP * 4)
      ramps.forEach((ramp, r) => data.set(ramp, r * STOPS * RAMP * 4))
      // MapLibre caches these and they apply to array uploads too, so set them for this one and put them back.
      const flip = gl.getParameter(gl.UNPACK_FLIP_Y_WEBGL)
      const premultiply = gl.getParameter(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL)
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false)
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false)
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, RAMP, rows, 0, gl.RGBA, gl.FLOAT, data)
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, flip)
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, premultiply)
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST)
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST)
      this.rampsUploaded = true
    }
    gl.uniform1i(u.u_ramps, RAMPS_UNIT)
    gl.activeTexture(gl.TEXTURE0)
  }

  /** Move the plants through the year: a uniform, plus a re-sort where a tree's branches come into or out of view. */
  setYear(year: number) {
    if (year === this.year) return
    this.year = year
    if (this.map) this.invalidate(false)
  }

  setFlavor(palette: ObjectPalette, ramps: Record<string, SeasonRamp> = this.ramps) {
    this.palette = palette
    if (ramps !== this.ramps) {
      this.ramps = ramps
      this.rampsUploaded = false
      // New ramps can move a tree's leaf, and with it whether its bare branches show.
      if (this.map) this.invalidate(false)
    }
    for (const model of this.models.values())
      for (const p of model.primitives) {
        p.color = palette[p.role] ?? p.color
        p.colorAlt = palette[`${p.role}-alt`] ?? p.color
        p.rampRow = this.rampRow(p.role)
      }
    this.map?.triggerRepaint?.()
  }

  onAdd(map: any, gl: WebGL2RenderingContext) {
    this.map = map

    this.program.start(gl)
    this.stillness = typeof matchMedia === 'function' ? matchMedia('(prefers-reduced-motion: reduce)') : null
    this.stillness?.addEventListener('change', this.onStillness)
    this.sunProgram.start(gl)

    for (const [name, model] of Object.entries(this.sources)) {
      const primitives = model.primitives.map(p => {
          const color = this.palette[p.material] ?? [p.color[0], p.color[1], p.color[2]]
          return {
            position: this.upload(gl, gl.ARRAY_BUFFER, p.position),
            normal: this.upload(gl, gl.ARRAY_BUFFER, p.normal),
            index: this.upload(gl, gl.ELEMENT_ARRAY_BUFFER, p.index),
            count: p.index.length,
            indexType: p.index.BYTES_PER_ELEMENT === 4 ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT,
            role: p.material,
            color,
            colorAlt: this.palette[`${p.material}-alt`] ?? color,
            occlusion: crownOcclusion(p.material, p.position),
            flutter: flutterOf(p.material, p.position, name.endsWith(FAR_SUFFIX)),
            rampRow: this.rampRow(p.material),
          }
        })
      this.models.set(name, {
        cullable: this.solid[name] ?? false,
        width: modelWidth(model),
        length: modelLength(model),
        primitives,
        flutters: primitives.some(p => p.flutter[0] > 0),
      })
    }
    this.farModel.clear()
    for (const name of this.models.keys()) {
      const far = `${name}${FAR_SUFFIX}`
      if (this.models.has(far)) this.farModel.set(name, far)
    }

    // The source arrives asynchronously and changes as you pan, so the instance
    // list is rebuilt rather than collected once.
    //
    // Only our own sources count. `sourcedata` fires for every tile of every
    // source in the style — basemap, terrain, transit — and the basemap alone
    // streams an order of magnitude more tiles than these three do, so an
    // unfiltered handler rebuilt the whole scene several times a second for
    // events that could not possibly have changed a tree.
    const ours = new Set(this.specs.map(s => s.source))
    const tilesChanged = followPaced(map, () => this.map && this.invalidate(true))
    this.onSourceData = event => {
      if (!event?.sourceId || ours.has(event.sourceId)) tilesChanged()
    }
    // Panning does not change which objects exist, only which of them are far
    // enough away to draw cheaply — so it asks for the cheap half of the work.
    const followsView = this.specs.some(s => s.followsView)
    this.onMoveEnd = () => this.invalidate(isFollowing(map) ? this.outgrown() : followsView || this.map.getZoom() !== this.gatheredZoom)
    map.on('sourcedata', this.onSourceData)
    this.stopSettled = onViewSettled(map, this.onMoveEnd)
    this.onMoveStart = () => {
      this.flutterArmed = true
      this.stopFlutter()
    }
    this.onIdle = () => this.startFlutter()
    map.on('movestart', this.onMoveStart)
    map.on('idle', this.onIdle)
    // The tiles are usually already loaded when the layer is added — turning
    // the setting on mid-session is the common case — and neither event would
    // fire again on their own.
    this.invalidate(true)
  }

  /**
   * Whether a followed view has left what the last gather covered. A following camera drifts and breathes
   * every frame, and gathering for each second of that re-stands the same objects.
   */
  private outgrown(): boolean {
    const area = this.gatheredArea
    const bounds = this.map.getBounds?.()
    if (!area || !bounds) return true
    if (Math.abs(this.map.getZoom() - this.gatheredZoom) >= FOLLOW_ZOOM_SLACK) return true
    const margin = Math.max(bounds.getEast() - bounds.getWest(), bounds.getNorth() - bounds.getSouth()) * FOLLOW_MARGIN
    return (
      bounds.getWest() - margin < area[0] || bounds.getSouth() - margin < area[1] ||
      bounds.getEast() + margin > area[2] || bounds.getNorth() + margin > area[3]
    )
  }

  /**
   * Queue a rebuild, coalescing the burst of events that caused it.
   *
   * Two things happen here, and both were needed to stop the map stuttering.
   *
   * It runs between frames rather than inside `render`. Gathering costs a few
   * milliseconds with a few thousand trees in view, and spending that inside
   * the render pass turns every tile that arrives during a pan into a dropped
   * frame. Deferred, the pending frame draws the previous scene and nothing
   * stalls; the objects are then a moment stale, which at a tree's size nobody
   * can see.
   *
   * And it waits for the burst to end. A source fires `sourcedata` twice per
   * tile, so panning across a city asked for about a hundred rebuilds where two
   * or three would have drawn exactly the same thing. `SETTLE` collapses those;
   * `AT_MOST` caps how long that can go on, so a long continuous pan keeps
   * planting trees as it goes rather than leaving them all until you stop.
   */
  private invalidate(gather: boolean) {
    this.needsGather ||= gather
    this.needsArrange = true
    const now = performance.now()
    if (!this.scheduled) this.pendingSince = now
    else clearTimeout(this.scheduled)
    const wait = Math.max(0, Math.min(SETTLE, AT_MOST - (now - this.pendingSince)))
    this.scheduled = setTimeout(() => {
      this.scheduled = 0
      if (!this.map) return
      // Tiles stream in all through a pan or orbit. Gathering on each stalls the
      // motion, so mid-move it runs at most every `MOVING_GATHER` ms.
      const now = performance.now()
      if (this.gathering) return
      if (this.needsGather && (!this.map.isMoving?.() || now - this.gatheredAt > MOVING_GATHER)) this.gather()
      else if (this.needsArrange) {
        this.arrange()
        this.map.triggerRepaint?.()
      }
    }, wait)
  }

  /**
   * Start a gather and run it a slice at a time. One in progress is never
   * restarted: tiles stream in for seconds after a pan, and restarting on each
   * meant a slow device never finished one. The next waits for it instead.
   */
  private gather() {
    this.gathering = this.gatherSteps()
    this.runSlice()
  }

  private runSlice() {
    const steps = this.gathering
    if (!steps || !this.map) return
    const until = performance.now() + (this.map.isMoving?.() ? SLICE : RESTING_SLICE)
    while (performance.now() < until) {
      let done: boolean | undefined
      try {
        done = steps.next().done
      } catch {
        // `queryTerrainElevation` throws for a point whose DEM tile has not loaded
        // yet. Drop this gather and try again, rather than leave it stuck forever.
        this.gathering = null
        this.invalidate(true)
        return
      }
      if (!done) continue
      this.gathering = null
      this.arrange()
      this.map.triggerRepaint?.()
      if (this.needsGather) this.invalidate(true)
      return
    }
    // Mid-gesture one slice a frame: chained timeouts ran slice after slice between frames and starved the map.
    if (this.map.isMoving?.()) this.sliceFrame = requestAnimationFrame(() => this.runSlice())
    else this.slice = setTimeout(() => this.runSlice(), 0)
  }

  private upload(gl: WebGL2RenderingContext, target: number, data: ArrayBufferView) {
    const buffer = gl.createBuffer()!
    gl.bindBuffer(target, buffer)
    gl.bufferData(target, data, gl.STATIC_DRAW)
    return buffer
  }

  /**
   * Stop listening and animating. `onRemove` does it, but a full `setStyle`
   * drops a custom layer without calling `onRemove`, so the owner calls this then.
   */
  detach(map: any) {
    if (this.onSourceData) map.off('sourcedata', this.onSourceData)
    this.stopSettled?.()
    this.stopSettled = undefined
    if (this.onMoveStart) map.off('movestart', this.onMoveStart)
    if (this.onIdle) map.off('idle', this.onIdle)
    this.stillness?.removeEventListener('change', this.onStillness)
    this.stopFlutter()
    if (this.scheduled) clearTimeout(this.scheduled)
    clearTimeout(this.slice)
    cancelAnimationFrame(this.sliceFrame)
    clearTimeout(this.leaveTimer)
    this.scheduled = 0
    this.gathering = null
    this.map = null
  }

  onRemove(map: any, gl: WebGL2RenderingContext) {
    this.detach(map)
    this.program.delete(gl)
    this.opaqueProgram.delete(gl)
    this.sunProgram.delete(gl)
    this.pools.delete(gl)
    this.glows.delete(gl)
    gl.deleteTexture(this.rampTexture)
    this.rampTexture = null
    for (const model of this.models.values())
      for (const p of model.primitives) {
        gl.deleteBuffer(p.position)
        gl.deleteBuffer(p.normal)
        gl.deleteBuffer(p.index)
      }
    this.models.clear()
    this.farModel.clear()
    this.retire()
    this.free(gl)
    this.batches = []
  }

  /**
   * Read every object the sources currently hold, and place it.
   *
   * The expensive half, and the one that only depends on the data: reading the
   * features, turning each into an instance — which parses OSM tags and hashes
   * an id — and projecting it. Panning cannot change any of it, so this runs
   * when a tile arrives or the zoom crosses a source's `minzoom`, and `arrange`
   * does the rest.
   *
   * `querySourceFeatures` returns each feature once per tile it appears in, so
   * an object on a tile boundary would otherwise be drawn twice — hence the id
   * set. Objects with no id are kept: a duplicate is better than a hole.
   */
  private *gatherSteps(): Generator<void> {
    this.needsGather = false
    this.gatheredAt = performance.now()
    const zoom = this.map.getZoom()
    this.gatheredZoom = zoom
    const placedNow: Placed[] = []

    const sampleGround = groundSampler(this.map)
    const heights = new Map<number, number>()
    const heightAt = (lng: number, lat: number) => {
      if (!sampleGround) return 0
      const key = Math.round((lng + 180) * 250_000) * 45_000_001 + Math.round((lat + 90) * 250_000)
      let h = heights.get(key)
      if (h === undefined) {
        h = sampleGround(lng, lat)
        heights.set(key, h)
      }
      return h
    }
    const seen = new Set<string>()

    const { lng: centerLng, lat: centerLat } = this.map.getCenter()
    const lngScale = Math.cos((centerLat * Math.PI) / 180)
    const bounds = this.map.getBounds?.()
    // Padded so a pan reveals objects already gathered.
    const pad = bounds ? Math.max(bounds.getEast() - bounds.getWest(), bounds.getNorth() - bounds.getSouth()) * 0.35 : 0
    const inView = (lng: number, lat: number) =>
      !bounds ||
      (lng >= bounds.getWest() - pad && lng <= bounds.getEast() + pad && lat >= bounds.getSouth() - pad && lat <= bounds.getNorth() + pad)
    this.gatheredArea = bounds ? [bounds.getWest() - pad, bounds.getSouth() - pad, bounds.getEast() + pad, bounds.getNorth() + pad] : null
    const outOfRange = new Set<Births>()
    for (const spec of this.specs) {
      const births = spec.grows ? this.birthsOf(spec) : undefined
      if (zoom < spec.minzoom) {
        // Out of its range every plant has gone, so each grows in again on the way back.
        births?.clear()
        if (births) outOfRange.add(births)
        continue
      }
      births?.begin(this.clock())
      spec.prepare?.(this.map, spec)
      if (spec.prepareSteps) yield* spec.prepareSteps()
      const features = yield* sourceFeatureSteps(this.map, spec.source, spec.sourceLayer)
      yield
      const positions = spec.positions ?? pointPositions
      const candidates: Array<[any, number, number, number]> = []
      let read = 0
      for (const feature of features) {
        if (++read % FEATURE_STEP === 0) yield
        const key = spec.distinct === false ? undefined : feature.id ?? feature.properties?.id
        if (key !== undefined) {
          const scoped = `${spec.sourceLayer}:${key}`
          if (seen.has(scoped)) continue
          seen.add(scoped)
        }
        const places = positions(feature)
        for (let i = 0; i < places.length; i++) {
          const [lng, lat] = places[i]
          // A spec regathered on every pan can skip what is off screen; it will be back.
          if (spec.followsView && !inView(lng, lat)) continue
          candidates.push([feature, i, lng, lat])
        }
      }
      // Trimmed to the budget before any instance is built or terrain read: those
      // are the expensive half, and a wood offers twice the trees it may draw.
      if (spec.budget !== undefined && candidates.length > spec.budget) {
        selectNearest(
          candidates,
          spec.budget,
          c => ((c[2] - centerLng) * lngScale) ** 2 + (c[3] - centerLat) ** 2,
        )
      }
      for (let c = 0; c < candidates.length; c++) {
        if (c % STEP === STEP - 1) yield
        const [feature, i, lng, lat] = candidates[c]
        const instance = spec.toInstance(feature, lng, lat, i)
        if (!instance) continue
        const placed: Placed = { instance, x: 0, y: 0, z: 0, perMetre: 0, gx: 0, gy: 0 }
        project(lng, lat, 0, placed)
        const meets = sampleGround ? spec.deck?.(instance) : null
        if (meets === 'clear' && this.surfaceAt) {
          // A span is tested at both ends as well as its middle: one lying beside a deck can reach under it.
          const half = ((instance.length ?? 0) / 2) * placed.perMetre
          const [dx, dy] = [Math.cos(instance.heading) * half, Math.sin(instance.heading) * half]
          const close = [[0, 0], [dx, dy], [-dx, -dy]].some(([ex, ey]) => {
            const at = unproject(placed.x + ex, placed.y + ey)
            const over = this.surfaceAt!(...at)
            return over !== null && over - heightAt(...at) < DECK_CLEARANCE
          })
          if (close) continue
        }
        const onDeck = this.standOn && meets !== 'clear' ? meets : null
        const along: [number, number] | undefined = onDeck === 'along' ? [Math.cos(instance.heading), Math.sin(instance.heading)] : undefined
        const deckAt = (lng: number, lat: number) => (onDeck ? this.standOn!(lng, lat, along) : null)
        let lifted: number | null = null
        if (sampleGround && instance.conform && instance.length) {
          const { x, y, perMetre } = placed
          const across = instance.conform === true ? 0 : instance.conform.across
          const ground = (east: number, south: number) => heightAt(...unproject(x + east * perMetre, y + south * perMetre))
          let [on, off, high] = [0, 0, false]
          const decked = groundPlane(instance.heading, instance.length, across, (east, south) => {
            const at = unproject(x + east * perMetre, y + south * perMetre)
            const deck = deckAt(...at)
            if (deck === null) return (off++, heightAt(...at))
            on++
            high ||= deck - heightAt(...at) > DECK_CLEARANCE
            return deck
          })
          // Half on a deck high over the ground is a span running in under it, not along it.
          const plane = on && off && high ? groundPlane(instance.heading, instance.length, across, ground) : decked
          placed.z = plane.elevation * perMetre
          placed.gx = plane.gx
          placed.gy = plane.gy
        } else if (!instance.length && (lifted = this.landmarkAt?.(lng, lat) ?? null) !== null) {
          // On a landmark's lawn: a park built over the water has only the river under it in the terrain.
          placed.raised = lifted - (sampleGround ? heightAt(lng, lat) : 0)
          placed.z = lifted * placed.perMetre
        } else if (sampleGround) {
          const deck = deckAt(lng, lat)
          if (deck !== null) placed.raised = deck - heightAt(lng, lat)
          placed.z = (deck ?? heightAt(lng, lat)) * placed.perMetre
        }
        if (instance.rise && instance.length) {
          const run = instance.rise / instance.length
          placed.gx += run * Math.cos(instance.heading)
          placed.gy += run * Math.sin(instance.heading)
        }
        if (births) {
          placed.key = Math.round(placed.x * KEY_CELLS) * KEY_CELLS + Math.round(placed.y * KEY_CELLS)
          placed.births = births
        }
        placedNow.push(placed)
      }
    }
    yield* this.birth(placedNow)
    this.placed = [...placedNow, ...this.leaving(placedNow, outOfRange, bounds)]
  }

  /** Seconds on the layer's own clock, which the shader's \`u_now\` reads too. */
  private clock() {
    return (performance.now() - this.epoch) / 1000
  }

  /**
   * Give each plant placed for the first time a moment to grow in from, rippling out from the
   * middle of the view; one still standing keeps its own, so a new tile or a pan does not replay it. See \`Births\`.
   */
  private *birth(placed: Placed[]): Generator<void> {
    const now = this.clock()
    const still = this.stillness?.matches ?? false
    const { x: cx, y: cy } = MercatorCoordinate.fromLngLat(this.map.getCenter(), 0)
    const canvas = this.map.getCanvas?.()
    const reach = mercatorPerPixel(this.map.getZoom()) * Math.max(canvas?.clientWidth ?? 1000, canvas?.clientHeight ?? 1000) * 0.6
    for (let i = 0; i < placed.length; i++) {
      if (i % (STEP * 2) === STEP * 2 - 1) yield
      const p = placed[i]
      if (p.key === undefined || !p.births) continue
      const { born, isNew } = p.births.of(p.key, () => {
        const away = Math.min(Math.hypot(p.x - cx, p.y - cy) / reach, 1)
        return still ? LONG_AGO : now + away * GROW_RIPPLE_SECONDS + (p.instance.tint ?? 0) * 0.08
      })
      p.born = born
      if (isNew) this.growingUntil = Math.max(this.growingUntil, born + GROW_SECONDS)
    }
  }

  /**
   * The plants the last gather had and this one lost, still to be drawn: each lingers a moment while in view, in
   * case a tile swap brings it straight back, then shrinks away. One out of its zoom range leaves at once, and one
   * off screen is simply dropped.
   */
  private leaving(next: Placed[], outOfRange: Set<Births>, bounds: { contains(point: [number, number]): boolean } | undefined): Placed[] {
    if (this.stillness?.matches) return []
    const now = this.clock()
    const standing = new Map<Births, Set<number>>()
    for (const p of next) {
      if (!p.births || p.key === undefined) continue
      let keys = standing.get(p.births)
      if (!keys) standing.set(p.births, (keys = new Set()))
      keys.add(p.key)
    }
    const out: Placed[] = []
    let lingering = false
    for (const p of this.placed) {
      if (!p.births || p.key === undefined || standing.get(p.births)?.has(p.key)) continue
      if (bounds && !bounds.contains(unproject(p.x, p.y))) continue
      if (p.died === undefined) {
        p.missingSince ??= now
        if (!outOfRange.has(p.births) && now - p.missingSince < GRACE_SECONDS) {
          out.push(p)
          lingering = true
          continue
        }
        p.died = now
        p.births.leave(p.key, now)
      }
      if (now - p.died >= GROW_SECONDS) continue
      out.push(p)
      this.growingUntil = Math.max(this.growingUntil, p.died + GROW_SECONDS)
    }
    clearTimeout(this.leaveTimer)
    // Look again once the lingering ones have waited long enough, or once the leaving ones are gone.
    if (out.length) this.leaveTimer = setTimeout(() => this.map && this.invalidate(lingering), (lingering ? GRACE_SECONDS : GROW_SECONDS) * 1000 + 50)
    return out
  }

  private birthsOf(spec: ObjectSourceSpec): Births {
    let births = this.births.get(spec)
    if (!births) this.births.set(spec, (births = new Births()))
    return births
  }

  /**
   * Sort the placed objects into per-model batches around the current view.
   *
   * The cheap half: one pass with no allocation per object beyond the typed
   * arrays themselves. Objects past `NEAR_PIXELS` are moved onto the model's
   * far variant, which is what lets the layer keep drawing out to the horizon —
   * both halves share a buffer layout, so it costs one more draw call rather
   * than a second code path.
   *
   */
  private arrange() {
    this.needsArrange = false
    const now = this.clock()
    this.placed = this.placed.filter(p => p.died === undefined || now - p.died < GROW_SECONDS)
    this.arrangeVersion++
    const zoom = this.map.getZoom()
    const origin = MercatorCoordinate.fromLngLat(this.map.getCenter(), 0)
    this.origin = [origin.x, origin.y, 0]

    const nearLimit = NEAR_PIXELS * mercatorPerPixel(zoom)
    const nearLimitSquared = zoom < FAR_BELOW_ZOOM ? 0 : nearLimit * nearLimit

    const buckets = new Map<string, Placed[]>()
    const add = (model: string, p: Placed, near: boolean) => {
      const which = near ? model : (this.farModel.get(model) ?? model)
      const list = buckets.get(which)
      if (list) list.push(p)
      else buckets.set(which, [p])
    }
    for (const p of this.placed) {
      const { model, tint = 0, shade } = p.instance
      const dx = p.x - origin.x
      const dy = p.y - origin.y
      const near = dx * dx + dy * dy <= nearLimitSquared
      const deciduous = this.deciduous[model]
      const ramp = deciduous && this.ramps[deciduous.role]
      if (!ramp) {
        add(model, p, near)
        continue
      }
      // Branches show under any crown not in full leaf; a crown with none left is not drawn at all.
      const leaf = rampAt(ramp, plantYear(this.year, phaseOf(tint, shade))).leaf
      if (leaf < 0.98) add(deciduous.bare, p, near)
      if (leaf > 0.02) add(model, p, near)
    }

    this.retire()

    this.batches = []
    let nextCastHash = 0
    let nextCastCount = 0
    for (const [model, group] of buckets) {
      const buffers = this.models.get(model)
      if (!buffers) continue
      const offset = new Float32Array(group.length * 3)
      const shape = new Float32Array(group.length * 4)
      const shade = new Float32Array(group.length)
      const tint = new Float32Array(group.length)
      const slope = new Float32Array(group.length * 2)
      const life = new Float32Array(group.length * 2)
      // A measured crown is sized against the near model's width even when the
      // far one is drawn, so a tree doesn't grow or shrink as it crosses the switch.
      const canonical = nearOf(model)
      const canonicalHash = hashString32(canonical)
      const nearWidth = this.models.get(canonical)?.width || 1
      const modelLen = buffers.length || 1
      let growing = false
      for (let i = 0; i < group.length; i++) {
        const p = group[i]
        const { instance, x, y, z, perMetre, gx, gy } = p
        if (p.died !== undefined || (p.born !== undefined && now - p.born < GROW_SECONDS)) growing = true
        const ph = mixHash32(
          canonicalHash ^
            mixHash32(Math.round(x * 1e7)) ^
            mixHash32(Math.round(y * 1e7) ^ 0x9e3779b9) ^
            mixHash32(Math.round(z * 1e5) ^ 0x85ebca6b) ^
            mixHash32(Math.round(instance.height * 100) ^ 0xc2b2ae35),
        )
        nextCastHash = (nextCastHash + ph) >>> 0
        nextCastCount++
        offset[i * 3] = x - origin.x
        offset[i * 3 + 1] = y - origin.y
        offset[i * 3 + 2] = z
        shape[i * 4] = instance.height * perMetre
        const across = instance.width === undefined ? instance.spread : instance.width / nearWidth
        shape[i * 4 + 1] = across * perMetre
        shape[i * 4 + 2] = instance.heading
        shape[i * 4 + 3] = instance.length === undefined ? 1 : instance.length / (modelLen * across)
        shade[i] = instance.shade
        tint[i] = instance.tint ?? 0
        slope[i * 2] = gx
        slope[i * 2 + 1] = gy
        life[i * 2] = p.born ?? LONG_AGO
        life[i * 2 + 1] = p.died ?? NEVER
      }
      const stretched = group.some(p => p.instance.length !== undefined)
      const raised = LAMPS[canonical] && group.some(p => p.raised) ? Float32Array.from(group, p => p.raised ?? 0) : undefined
      this.batches.push({ model, offset, shape, shade, tint, slope, life, count: group.length, stretched, growing, raised, buffers: null })
    }
    if (nextCastHash !== this.lastCastHash || nextCastCount !== this.lastCastCount) {
      this.lastCastHash = nextCastHash
      this.lastCastCount = nextCastCount
      this.shadowVersion++
    }
  }

  /** How many objects are drawn right now, and with which model. Dev only. */
  get drawn(): Array<{ model: string; count: number }> {
    return this.batches.map(b => ({ model: b.model, count: b.count }))
  }

  render(gl: WebGL2RenderingContext, args: any) {
    // Buffers a rebuild replaced. Freed here rather than where they are
    // retired, because `arrange` runs between frames and deleting a bound
    // buffer there would unbind it under MapLibre's cached GL state.
    this.free(gl)
    if (!this.batches.length) return
    const program = this.program.use(gl)
    const opaqueProgram = this.opaqueProgram.use(gl)
    if (!program || !opaqueProgram) return void this.map.triggerRepaint()

    // The matrix maps mercator world coordinates to clip space. Shifting it by
    // the origin is what lets the instance offsets stay small.
    const matrix = args?.defaultProjectionData?.mainMatrix ?? args?.modelViewProjectionMatrix ?? args
    const shifted = translate(matrix as ArrayLike<number>, this.origin)
    const range: [number, number] | undefined = args?.depthRangeFor3D

    gl.enable(gl.DEPTH_TEST)
    gl.depthFunc(gl.LEQUAL)
    if (range) gl.depthRange(range[0], range[1])
    gl.disable(gl.STENCIL_TEST)
    // Back faces are culled per model, and that is a correctness fix rather
    // than a saving — see `cullable` and `OBJECT_SOLID`.
    //
    // Drawing both faces is fine while the depth buffer can tell the front of a
    // crown from its back. In the plan view it once could not: the camera
    // retreats to fake an orthographic projection (see `updateCameraProjection`)
    // and took the far-to-near ratio from ~84 to ~5800, so a tree a couple of
    // metres thick sat inside one quantisation step. Front and back landed on
    // the same value, `LEQUAL` let whichever came later in the index buffer win,
    // and since a back face is lit by the opposite normal the crown shattered
    // into light and dark wedges that crawled as the camera moved. Closing the
    // clip planes around the map fixed the precision; culling stays because it
    // removes the losing half of the argument outright rather than relying on
    // there being enough depth to settle it.
    //
    // Both instance scales are positive, so nothing between the model and here
    // flips a face; which way round its outward faces land is fixed by the
    // frame it is drawn in, and `FRONT_FACE` is where that is worked out.
    gl.cullFace(gl.BACK)
    gl.frontFace(FRONT_FACE === 'cw' ? gl.CW : gl.CCW)

    const lights = this.lights
    this.lights = null
    this.drawObjects(gl, opaqueProgram, program, shifted, lights)
    gl.bindVertexArray(null)
    if (lights && lights.strength > 0 && this.opacity >= 1) {
      gl.enable(gl.BLEND)
      gl.blendFunc(gl.ONE, gl.ONE)
      gl.depthMask(false)
      gl.disable(gl.CULL_FACE)
      this.glows.draw(gl, shifted, undefined, 1, billboardScale({ zoom: this.map.getZoom(), fov: args.fov, width: gl.drawingBufferWidth, height: gl.drawingBufferHeight }))
      gl.depthMask(true)
      gl.disable(gl.BLEND)
    }

    // MapLibre's painter caches GL state; invalidate what we touched.
    const context = this.map.painter?.context
    if (context)
      // `frontFace` and `cullFaceSide` matter as much as the rest: MapLibre
      // only re-issues a state call when its cached value differs, so a layer
      // that leaves the winding on `CW` without saying so has every extrusion
      // drawn after it inside-out.
      for (const key of ['program', 'bindVertexBuffer', 'bindElementBuffer', 'bindVertexArray',
        'depthMask', 'depthFunc', 'depthRange', 'blend', 'cullFace', 'cullFaceSide', 'frontFace'])
        if (context[key]) context[key].dirty = true

    if (this.flutterUntil && performance.now() >= this.flutterUntil) this.stopFlutter()
    if (this.clock() < this.growingUntil) this.map.triggerRepaint()
  }

  private drawObjects(
    gl: WebGL2RenderingContext,
    opaque: { program: WebGLProgram; u: Uniforms<string> },
    cutout: { program: WebGLProgram; u: Uniforms<string> },
    matrix: Float32Array,
    lights: GroundLights | null,
  ) {
    const now = performance.now()
    const timeSec = (now / 1000) % FLUTTER_CLOCK_WRAP
    const clockNow = this.clock()
    const gain = this.flutterGain(now)
    const lightDir = this.lightDirection()
    const sun = this.sun
    this.sun = null
    const shade = liveBuildingShade()
    const shadowAlpha = shade ? shade.shadowAlpha * shade.groundOpacity() : 0
    const shadowColor = shade?.shadowColor ?? [0, 0, 0]
    const sunMatrix = sun ? lightAbout(sun.light, this.origin) : IDENTITY_MATRIX
    const lightUv = lights ? lightAbout(lights.uv, this.origin) : IDENTITY_MATRIX
    const perMetre = this.placed[0]?.perMetre ?? 1
    const night = !!lights && lights.strength > 0
    const anyGrowingNow = clockNow < this.growingUntil

    const ghost = ghostBlend(gl, this.opacity)
    gl.depthMask(!ghost)
    if (!ghost) gl.disable(gl.BLEND)

    const prepared = new Set<WebGLProgram>()
    let active: { program: WebGLProgram; u: Uniforms<string> } | null = null
    const useProg = (target: { program: WebGLProgram; u: Uniforms<string> }) => {
      if (active === target) return target.u
      active = target
      gl.useProgram(target.program)
      if (!prepared.has(target.program)) {
        prepared.add(target.program)
        const { u } = target
        gl.uniformMatrix4fv(u.u_matrix, false, matrix)
        gl.uniform1f(u.u_time, timeSec)
        gl.uniform1f(u.u_now, clockNow)
        gl.uniform3fv(u.u_light, lightDir)
        gl.uniform1f(u.u_ambient, 0.58)
        bindSun(gl, u, sun)
        gl.uniform1f(u.u_shadowAlpha, shadowAlpha)
        gl.uniform3fv(u.u_shadowColor, shadowColor)
        gl.uniformMatrix4fv(u.u_sunLight, false, sunMatrix)
        bindLights(gl, u, lights)
        gl.uniformMatrix4fv(u.u_lightUv, false, lightUv)
        gl.uniform1f(u.u_perMetre, perMetre)
        gl.uniform1f(u.u_year, this.year)
        this.bindRamps(gl, u)
      }
      return target.u
    }

    const seasonalCutout = new Map<string, boolean>()
    const isSeasonalCutout = (role: string) => {
      let hit = seasonalCutout.get(role)
      if (hit === undefined) {
        hit = roleNeedsSeasonalCutout(this.ramps, role, this.year)
        seasonalCutout.set(role, hit)
      }
      return hit
    }

    for (const batch of this.batches) {
      const model = this.models.get(batch.model)
      if (!model) continue
      const batchGrowing = batch.growing && anyGrowingNow
      if (model.cullable) gl.enable(gl.CULL_FACE)
      else gl.disable(gl.CULL_FACE)
      for (const primitive of model.primitives) {
        const needsCutout = batchGrowing || SHEER.has(primitive.role) || isSeasonalCutout(primitive.role)
        const u = useProg(needsCutout ? cutout : opaque)
        this.bindArrays(gl, batch, primitive)
        gl.uniform3fv(u.u_color, primitive.color)
        gl.uniform3fv(u.u_color_alt, primitive.colorAlt)
        gl.uniform1i(u.u_rampRow, primitive.rampRow)
        if (needsCutout) gl.uniform1f(u.u_sheer, SHEER.has(primitive.role) ? 1 : 0)
        gl.uniform3fv(u.u_occlusion, primitive.occlusion)
        gl.uniform1f(u.u_lamp, night && primitive.role === 'lamp' ? 1 : 0)
        const [amplitude, held, run] = primitive.flutter
        gl.uniform3f(u.u_flutter, amplitude * gain, held, run)
        gl.drawElementsInstanced(gl.TRIANGLES, primitive.count, primitive.indexType, 0, batch.count)
      }
    }
  }

  /** The flutter's strength now: eased in as it starts and out before it stops, 0 between. */
  private flutterGain(now: number): number {
    if (!this.flutterUntil) return 0
    const rise = (now - (this.flutterUntil - FLUTTER_MS)) / FLUTTER_FADE_IN_MS
    const fall = (this.flutterUntil - now) / FLUTTER_FADE_OUT_MS
    const t = Math.max(0, Math.min(1, rise, fall))
    return t * t * (3 - 2 * t)
  }

  /**
   * Flutter for a while after the map settles, if a fluttering object is in view.
   *
   * `map.repaint` keeps frames coming without the map firing `idle` on each
   * one, which a custom layer's own `triggerRepaint` would; everything waiting
   * on idle has already had it, since this starts from one.
   */
  private startFlutter() {
    if (!this.flutterArmed || !this.map) return
    if (this.stillness?.matches || (this.map.getPitch?.() ?? 0) < FLUTTER_MIN_PITCH) return
    if (!this.flutteringInView()) return
    this.flutterArmed = false
    this.flutterUntil = performance.now() + FLUTTER_MS
    this.map.repaint = true
    // Ends it even if no frame gets there, say when every batch has gone.
    this.flutterTimer = setTimeout(() => this.stopFlutter(), FLUTTER_MS + 100)
  }

  private stopFlutter() {
    if (!this.flutterUntil) return
    this.flutterUntil = 0
    clearTimeout(this.flutterTimer)
    if (this.map) this.map.repaint = false
  }

  /** Whether any fluttering object stands inside the current viewport. */
  private flutteringInView(): boolean {
    const bounds = this.map.getBounds?.()
    if (!bounds) return false
    const corner: Placed = { instance: null as any, x: 0, y: 0, z: 0, perMetre: 0, gx: 0, gy: 0 }
    project(bounds.getWest(), bounds.getNorth(), 0, corner)
    const [x0, y0] = [corner.x, corner.y]
    project(bounds.getEast(), bounds.getSouth(), 0, corner)
    const [x1, y1] = [corner.x, corner.y]
    for (const batch of this.batches) {
      if (!this.models.get(batch.model)?.flutters) continue
      for (let i = 0; i < batch.count; i++) {
        const x = batch.offset[i * 3] + this.origin[0]
        const y = batch.offset[i * 3 + 1] + this.origin[1]
        if (x >= x0 && x <= x1 && y >= y0 && y <= y1) return true
      }
    }
    return false
  }

  /** Set a batch's buffers and vertex arrays aside, to be freed inside a frame. */
  private retire() {
    for (const batch of this.batches) {
      if (batch.buffers) this.retired.push(batch.buffers)
      if (batch.arrays) this.retiredArrays.push(...batch.arrays.values())
    }
  }

  private free(gl: WebGL2RenderingContext) {
    for (const buffers of this.retired)
      for (const buffer of Object.values(buffers)) gl.deleteBuffer(buffer)
    for (const array of this.retiredArrays) gl.deleteVertexArray(array)
    this.retired.length = 0
    this.retiredArrays.length = 0
  }

  /** Bind a batch's instances with one primitive of a model: a vertex array made the first time, and only bound after. */
  private bindArrays(gl: WebGL2RenderingContext, batch: Batch, primitive: { position: WebGLBuffer; normal: WebGLBuffer; index: WebGLBuffer }) {
    const made = batch.arrays?.get(primitive)
    if (made) return gl.bindVertexArray(made)
    const array = gl.createVertexArray()!
    gl.bindVertexArray(array)
    this.bindInstances(gl, batch)
    bindVec3(gl, LOC.a_position, primitive.position)
    bindVec3(gl, LOC.a_normal, primitive.normal)
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, primitive.index)
    ;(batch.arrays ??= new Map()).set(primitive, array)
  }

  /**
   * Point the instance attributes at this batch, uploading it the first time.
   * The data only changes when `arrange` runs.
   */
  private bindInstances(gl: WebGL2RenderingContext, batch: Batch) {
    const fresh = !batch.buffers
    batch.buffers ??= {
      offset: gl.createBuffer()!,
      shape: gl.createBuffer()!,
      shade: gl.createBuffer()!,
      tint: gl.createBuffer()!,
      slope: gl.createBuffer()!,
      life: gl.createBuffer()!,
    }
    const attach = (buffer: WebGLBuffer, data: Float32Array, loc: number, size: number) => {
      gl.bindBuffer(gl.ARRAY_BUFFER, buffer)
      if (fresh) gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW)
      gl.enableVertexAttribArray(loc)
      gl.vertexAttribPointer(loc, size, gl.FLOAT, false, 0, 0)
      gl.vertexAttribDivisor(loc, 1)
    }
    attach(batch.buffers.offset, batch.offset, LOC.a_offset, 3)
    attach(batch.buffers.shape, batch.shape, LOC.a_shape, 4)
    attach(batch.buffers.shade, batch.shade, LOC.a_shade, 1)
    attach(batch.buffers.tint, batch.tint, LOC.a_tint, 1)
    attach(batch.buffers.slope, batch.slope, LOC.a_slope, 2)
    attach(batch.buffers.life, batch.life, LOC.a_life, 2)
  }

  receiveSun(frame: SunFrame) {
    this.sun = frame
  }

  receiveLights(lights: GroundLights) {
    this.lights = lights
  }

  /** The pool each lamp throws on the ground, into the map's lamplight. */
  drawLights(gl: WebGL2RenderingContext, frame: OcclusionFrame) {
    if (this.lampsVersion !== this.arrangeVersion) {
      this.lampsVersion = this.arrangeVersion
      const { pools, glows } = this.lampLights()
      this.pools.set(gl, pools)
      this.glows.set(gl, glows)
    }
    this.pools.draw(gl, lightAbout(frame.matrix, this.origin))
  }

  /** Every lamp's pool on the ground and the glow round its head, in the layer's frame. */
  private lampLights(): { pools: Float32Array; glows: Float32Array } {
    const pools: number[] = []
    const glows: number[] = []
    const perMetre = this.placed[0]?.perMetre ?? 0
    for (const batch of this.batches) {
      const lamp = LAMPS[batch.model.replace(FAR_SUFFIX, '')]
      if (!lamp) continue
      const height = this.modelHeight(batch.model)
      for (let i = 0; i < batch.count; i++) {
        const [x, y, z] = [batch.offset[i * 3], batch.offset[i * 3 + 1], batch.offset[i * 3 + 2]]
        const share = groundShare(batch.raised?.[i] ?? 0)
        if (share > 0) pools.push(x, y, 0, lamp.reach * perMetre, ...lamp.color.map(c => c * share))
        glows.push(x, y, z + height * lamp.head * batch.shape[i * 4], lamp.glow * perMetre, ...lamp.color.map(c => c * LAMP_GLOW))
      }
    }
    return { pools: new Float32Array(pools), glows: new Float32Array(glows) }
  }

  /** Where the taller objects stand, from overhead, for the ground's occlusion: a tree closes in the ground under its crown. */
  drawOcclusion(gl: WebGL2RenderingContext, frame: OcclusionFrame) {
    if (!this.batches.length || !this.placed.length) return
    const least = OCCLUDING_HEIGHT * this.placed[0].perMetre
    const depth = this.sunProgram.use(gl)
    if (!depth) return
    gl.useProgram(depth.program)
    gl.uniformMatrix4fv(depth.u.u_matrix, false, lightAbout(frame.matrix, this.origin))
    for (const batch of this.batches) {
      const model = this.models.get(shadowModel(batch, this.models))
      if (!model || this.tallest(batch) < least) continue
      for (const primitive of model.primitives) {
        if (SHEER.has(primitive.role)) continue
        this.bindArrays(gl, batch, primitive)
        gl.drawElementsInstanced(gl.TRIANGLES, primitive.count, primitive.indexType, 0, batch.count)
      }
    }
    gl.bindVertexArray(null)
  }

  /** Into the sun's shadow map, mid-pass in the map's shading: what is too short to show there is left out. */
  drawSunDepth(gl: WebGL2RenderingContext, frame: SunFrame) {
    if (!this.batches.length || !this.placed.length) return
    const least = (SUN_MIN_TEXELS * frame.texelMetres) * this.placed[0].perMetre
    const depth = this.sunProgram.use(gl)
    if (!depth) return
    gl.useProgram(depth.program)
    gl.uniformMatrix4fv(depth.u.u_matrix, false, lightAbout(frame.light, this.origin))
    for (const batch of this.batches) {
      const name = shadowModel(batch, this.models)
      const model = this.models.get(name)
      if (!model || this.tallest(batch) < least) continue
      for (const primitive of model.primitives) {
        if (SHEER.has(primitive.role)) continue
        this.bindArrays(gl, batch, primitive)
        gl.drawElementsInstanced(gl.TRIANGLES, primitive.count, primitive.indexType, 0, batch.count)
      }
    }
    gl.bindVertexArray(null)
  }

  /** A model's height in its own units. */
  private modelHeight(name: string): number {
    let height = this.heights.get(name)
    if (height === undefined) {
      height = 0
      for (const p of this.sources[name]?.primitives ?? [])
        for (let i = 1; i < p.position.length; i += 3) height = Math.max(height, p.position[i])
      this.heights.set(name, height)
    }
    return height
  }

  /** The tallest instance in a batch, in mercator units. */
  private tallest(batch: Batch): number {
    if (batch.tallest !== undefined) return batch.tallest
    const height = this.modelHeight(batch.model)
    let scale = 0
    for (let i = 0; i < batch.count; i++) scale = Math.max(scale, batch.shape[i * 4])
    return (batch.tallest = scale * height)
  }

  /**
   * The style's own light, so objects agree with the buildings beside them.
   * MapLibre dots it with inward-facing extrusion normals, so for our outward
   * normals the horizontal part is reversed.
   */
  private lightDirection(): [number, number, number] {
    const [x, y, z] = styleLight(this.map).position
    const length = Math.hypot(x, y, z) || 1
    return [-x / length, -y / length, z / length]
  }
}

function bindVec3(gl: WebGL2RenderingContext, loc: number, buffer: WebGLBuffer) {
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer)
  gl.enableVertexAttribArray(loc)
  gl.vertexAttribPointer(loc, 3, gl.FLOAT, false, 0, 0)
  gl.vertexAttribDivisor(loc, 0)
}
