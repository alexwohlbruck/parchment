/**
 * 3D landmarks, drawn in place of the buildings they replace.
 *
 * The opposite problem to `ObjectLayer`. That one draws thousands of copies of
 * a few tiny models, so it is built around instancing and colour roles; this
 * one draws a handful of large, unique models, each placed once, with real
 * materials — a lattice tower is a few quads with holes cut by an alpha mask,
 * and without the mask it is a brown pyramid. So: one draw per primitive per
 * landmark, a texture where the model has one, and nothing instanced.
 *
 * Three things make a landmark read as part of the map rather than pasted on:
 *
 *   lighting  The same formula MapLibre's fill-extrusion shader uses, against
 *             the same style light, so a landmark's wall and the office block
 *             beside it are exactly as bright as each other.
 *   shadows   Cast into the sun's shadow map the buildings are (see
 *             `shadowCasters` in `map/building-shade.ts`), so a landmark's
 *             shadow has the buildings' direction, length, softness and
 *             darkness — and where the two overlap, it does not double up.
 *   replacing The layer reports the OSM refs it is drawing models for, and the
 *             caller filters them out of the building layers. Only refs whose
 *             model has loaded are reported, so the building stays until the
 *             landmark can take its place.
 *
 * Placement is a position, a bearing, a scale and an elevation and nothing
 * else, which is the model frame Barrelman documents: +Y up, -Z north, +X
 * east, metres, origin at the anchor, at the lowest ground under the
 * footprint. The model is set on the terrain whole, never bent to it (see
 * `landmark-ground`), and the elevation then raises or sinks it; see
 * `elevationGround`.
 *
 * A few landmarks move: a Ferris wheel turns. Such a model carries a standard
 * glTF clip of rigid node motion (see `poseGlb`), and its moving parts are
 * drawn through their node's matrix each frame, shadow included. The layer
 * asks for frames only while a moving landmark is on screen, so a map with
 * none in view stays idle, and it holds them at rest for anyone who prefers
 * reduced motion.
 */
import { styleLight } from '@/lib/map/lighting/style-light'
import { sourceFeatureSteps, sourceTileFeatureSteps } from '@/lib/map/rendering/source-features'
import { parseGlb, poseGlb, type GlbAnimation, type GlbModel } from '@/lib/map-objects/glb.mjs'
import {
  elevationGround,
  groundContacts,
  groundModel,
  groundSink,
  modelGround,
  type Contact,
  type ModelGround,
} from './landmark-ground'
import {
  ENTRANCE_GLOW,
  GROUND_GRID,
  lngLatToModel,
  materialColor,
  materialRole,
  groundGrid,
  isWindow,
  materialEmission,
  modelToLngLat,
  paletteFor,
  parseLandmark,
  type Footprint,
  type Landmark,
  type LandmarkFlavor,
  type LandmarkKind,
} from './landmarks'
import { batchPrimitives } from './landmark-batches'
import { standingSurface, surfaceHeight, type StandingSurface } from './landmark-surfaces'
import { HALO_FLOATS, NEON_HALO, neonHalos, packHalos } from './neon-halos'
import { frameTask } from '@/lib/map/rendering/frame-task'
import { followPaced } from '@/lib/map/camera/view-settled'
import { planCoverage, type Coverage } from './landmark-coverage'
import { groundSampler, project } from '@/lib/map-objects/object-projection'
import { tileBounds } from '@/lib/map-objects/tile-lines'
import { mercator } from '@/lib/map-decks/deck-geometry'
import { terrainSampler, type HeightsLoader, type TerrainSampler } from '@/lib/map-decks/ground'
import { fillCarving, type TerrainCarver } from '@/lib/map-terrain/terrain-carver'
import { fillAt, groundFillSteps, laid, type GroundFill } from '@/lib/map-terrain/fill'
import { TERRAIN_TILES } from '@/lib/map-style/terrain'
import { FACADE_UNIFORMS, setFacadeUniforms } from '@/lib/map/lighting/facade-shader'
import { bindSun, SUN_SHADOW_UNIFORMS, type SunFrame } from '@/lib/map/lighting/sun-shadow'
import {
  billboardScale,
  bindLights,
  LAMP_LIGHT_UNIFORMS,
  LightPools,
  type GroundLights,
} from '@/lib/map/lighting/lamp-light'
import { landmarkGlows, landmarkPools } from './landmark-lights'
import { liveBuildingShade, type OcclusionFrame } from '@/lib/map/lighting/building-shade'
import { LazyProgram, type Uniforms } from '@/lib/map/rendering/gl-program'
import { METERS_PER_DEGREE } from '@/lib/geo/earth'
import { IDENTITY_MATRIX } from '@/lib/map/rendering/matrix'
import {
  LOC,
  DRAW_VS,
  CROWN_MIN_HEIGHT,
  CROWN_SHARE,
  DRAW_FS,
  SUN_DEPTH_FS,
  SEED_FS,
  GLOW_VS,
  GLOW_FS,
  HALO_VS,
  HALO_FS,
  GLOW_RADIUS,
} from '@/lib/map-objects/landmarks/landmark-shaders'
import { type Anchor, anchorMatrix, eyeOf, localMatrix } from '@/lib/map/rendering/matrix'
import {
  type Placement,
  type Reach,
  placementKey,
  rememberedFills,
  groupByTile,
  reachesTile,
  landmarksUnder,
} from '@/lib/map-objects/landmarks/landmark-tiles'

/** Debounce for rebuilding the placement list; see `ObjectLayer.invalidate`. */
const SETTLE = 80

/**
 * Longest the buildings under a view's landmarks wait for the rest of its
 * models before they are hidden; see `report`.
 */
const REPORT_HOLD_MS = 1500

/**
 * Zoom levels below its minzoom that a landmark already on screen is kept
 * for, and below its detail zoom that the detail model is. Without it, a
 * pinch that wavers around the threshold swaps one for the other back and
 * forth.
 */
const MINZOOM_HYSTERESIS = 0.3

/**
 * How long a model no placement wants stays on the GPU, so panning back to
 * it does not refetch it. Past `MAX_IDLE_MODELS` the longest unwanted go
 * sooner, so touring a city full of landmarks does not keep every one.
 */
const EVICT_AFTER_MS = 600_000
const MAX_IDLE_MODELS = 48

/** How often to look for models to evict. */
const EVICT_EVERY_MS = 5_000

/**
 * How long a landmark that has left keeps being drawn, at most, while the
 * buildings it hid are laid out again. A filter change re-parses the whole
 * building source in the worker, and dropping the model before that lands
 * leaves an empty lot for a few frames.
 */
const LINGER_MS = 1500

/** Milliseconds a moving part's shadow holds a pose: the maps it is cast into are drawn again at this pace, not every frame. */
const CAST_POSE_MS = 66

/** Its name among the terrain carver's owners; ranked first, so a tunnel is cut into filled ground. */
const CARVER_OWNER = 'landmarks'

/** A 0–1 value stable per landmark, so its lit windows do not reshuffle as it reloads. */
function seedOf(id: string): number {
  let h = 2166136261
  for (let i = 0; i < id.length; i++) h = Math.imul(h ^ id.charCodeAt(i), 16777619)
  return (h >>> 0) / 4294967296
}

type BatchLighting = { flavor: LandmarkFlavor; colors: Float32Array; emissions: Float32Array }

/** One draw: a single textured primitive, or several untextured ones; see `batchPrimitives`. */
type Batch = {
  vao: WebGLVertexArrayObject
  buffers: WebGLBuffer[]
  count: number
  indexType: number
  /** Per source primitive, in `a_material` order. */
  materials: Array<{
    /** sRGB, to match what the rest of the pipeline writes straight out. */
    color: [number, number, number]
    /** The glTF material's name, which is how windows and doors are found. */
    name: string
  }>
  texture: WebGLTexture | null
  /** Whether the texture paints colour (opaque), as opposed to only cutting with alpha. */
  painted: boolean
  cutoff: number
  doubleSided: boolean
  /** Below 1, translucent glass, drawn after everything opaque; see `drawGlass`. */
  opacity: number
  /** The moving node it is drawn with, or -1; see `poseGlb`. */
  node: number
}

type Model = {
  /** Known once loaded; see `LandmarkKind`. */
  kind: LandmarkKind
  /** Parsed and decoded, waiting for the next frame to put it on the GPU. */
  pending: { glb: GlbModel; images: Array<ImageBitmap | null> } | null
  batches: Batch[] | null
  /** Plan extent in the model's own metres, once it has loaded. */
  footprint: Footprint | null
  /** What it covers in plan, once it has loaded; see `insideFootprint`. */
  coverage?: Coverage
  /** When a placement last wanted it; see EVICT_AFTER_MS. */
  used: number
  /** It will not load; its building stays. */
  failed?: boolean
  /** Its clip, for a model with parts that move. */
  animation: GlbAnimation | null
  /** The moving nodes' matrices, and the clip time they are for. */
  pose: { at: number; nodes: Map<number, Float32Array> } | null
  /** The pose its shadow is cast in; see `CAST_POSE_MS`. */
  castPose: { at: number; nodes: Map<number, Float32Array> } | null
  /** Metres from its origin that it reaches, sideways or up, once loaded. */
  reach: number
  /** Metres from its ground to its top, once loaded. */
  height: number
  /** Where it could touch the ground, once loaded; see `groundContacts`. */
  contacts: Contact[] | null
  /** Its lawns and walkways, for objects to stand on, once loaded; null for a model with none. See `standOn`. */
  surface: StandingSurface | null
  /** Its signs' glows, packed by `packHalos` once loaded, and on the GPU once uploaded; see HALO_VS. */
  halos: { data: Float32Array; vao: WebGLVertexArrayObject | null; buffer: WebGLBuffer | null } | null
  /** The pools its lamps and signs throw on the ground, by `landmarkPools` once loaded, and on the GPU once first drawn. */
  lights: { data: Float32Array; pools: LightPools | null } | null
  /** The glow round each of its lamps, by `landmarkGlows`, likewise. */
  glows: { data: Float32Array; pools: LightPools | null } | null
}

/** What a landmark stands in for: OSM refs, and basemap ids found by footprint. */
export type Replaced = { refs: string[]; featureIds: number[] }

/** All of a placement that its shadow and its foot on the ground are drawn from. */
const castKey = (p: Placement) =>
  `${p.id}|${p.detailed}|${p.placed.x},${p.placed.y},${p.placed.z}|${p.bearing},${p.scale}|${p.elevated.groundAt},${p.elevated.floor}|${p.ground.join()}`

function sameEntrances(a: Array<[number, number, number]>, b: Array<[number, number, number]>): boolean {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++)
    if (a[i][0] !== b[i][0] || a[i][1] !== b[i][1] || a[i][2] !== b[i][2]) return false
  return true
}

function sameStrings(a: string[], b: string[]): boolean {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false
  return true
}

export class LandmarkLayer {
  id: string
  type = 'custom' as const
  renderingMode = '3d' as const

  private map: any
  private draw!: LazyProgram
  private sunDepth!: LazyProgram
  private seed!: LazyProgram
  /** This frame's sun shadow map, handed over by the map's shading before this layer draws. */
  private sun: SunFrame | null = null
  private lights: GroundLights | null = null
  private glow!: LazyProgram
  private halo!: LazyProgram
  private quad: { vao: WebGLVertexArrayObject; buffer: WebGLBuffer } | null = null
  private evicted = 0
  private models = new Map<string, Model>()
  private placements: Placement[] = []
  private version = 0
  /** What the placements cast as of the last gather; see `castKey`. */
  private cast = ''

  /**
   * Changes whenever what this layer casts does, so the shading can keep
   * its shadow map between frames. While a moving part turns on screen its
   * shadow turns with it, a pose every `CAST_POSE_MS`.
   */
  get shadowVersion(): number {
    return this.moving ? -1 - Math.floor(performance.now() / CAST_POSE_MS) : this.version
  }
  /** Whether a moving part was drawn on screen in the last frame. */
  private moving = false
  /** Landmarks that have left, still drawn until their buildings are back. */
  private leaving: Placement[] = []
  private lingering = 0
  /**
   * Building keys hidden, and the landmark each is hidden for. Kept between
   * gathers: the tiles that proved a building lies inside a landmark come
   * and go as the map zooms, and forgetting it with them flips the filter —
   * and so re-lays out every building — on every zoom step.
   */
  private hiddenFor = new Map<string | number, string>()
  /** Per loaded building tile: the placements it has been judged against, which pieces lie on which, and each key's piece indices. */
  private tileJudgements = new Map<string, { judged: Set<string>; inside: Map<number, string[]>; piecesByKey: Map<string | number, number[]> }>()
  private gatherZoomLow = Infinity
  private gatherZoomHigh = -Infinity
  private terrainVersion = 0
  private placementStamp = new WeakMap<Placement, { terrainVersion: number; hasFootprint: boolean; fill: GroundFill | undefined }>()
  /**
   * The ground each placed model was built on, by placement, once every
   * contact has been read off loaded terrain — it does not change after, and
   * reading it is a few hundred samples.
   */
  private grounds = new Map<string, ModelGround>()
  /** The terrain filled under each placed model, by placement; see `map-terrain/fill.ts`. */
  private fills = new Map<string, GroundFill>()
  /** The terrain's own heights at one zoom, before anything is filled into them. */
  private bare: TerrainSampler | null = null
  /** Buildings found inside a drawn landmark's footprint, by the last gather. */
  private contained: Replaced = { refs: [], featureIds: [] }
  private replaced = ''
  private credited = ''
  /** When the report started waiting for models; see `report`. */
  private holding: number | null = null
  private scheduled: ReturnType<typeof setTimeout> | 0 = 0
  private gathering = frameTask(() => this.gatherSteps())
  private listeners: Array<[string, (...args: any[]) => void]> = []
  /** `prefers-reduced-motion`; when it matches, moving parts hold still at t = 0. */
  private stillness: MediaQueryList | null = null

  /** DEV only: placements from a local catalog, standing in for the tiles' own and the ones they `supersede`, with their model files. */
  private preview: { features: any[]; supersede: string[]; files: Record<string, string> } | null = null

  constructor(
    private options: {
      id: string
      source: string
      sourceLayer: string
      /** Where a model file name is fetched from. */
      modelUrl: (file: string) => string
      /** Called with what is being drawn as landmarks whenever that changes. */
      onReplace: (replaced: Replaced) => void
      /**
       * The layers' building sources, searched for buildings that sit wholly
       * inside a landmark's footprint — see `insideFootprint`.
       */
      buildings?: Array<{ source: string; sourceLayer: string }>
      /** Called with the credits of the models being drawn whenever they change. */
      onAttribution?: (credits: string[]) => void
      /** How a landmark joins the map's flavor: its palette, and whether it is night. */
      flavor: LandmarkFlavor
      /** Fills the terrain under each landmark, beside whatever else carves it; none without. */
      carver?: TerrainCarver
      /** Reads the terrain source's tiles, where something nearer than the network has them. */
      heights?: HeightsLoader
      /** Called when the ground landmarks lay down for objects changes: a model with lawns loaded, or moved; see `standOn`. */
      onSurfaces?: () => void
    },
  ) {
    this.id = options.id
  }

  /** Below 1 the models draw see-through, as the buildings do over an indoor basement. */
  private opacity = 1

  setOpacity(opacity: number) {
    this.opacity = opacity
    this.map?.triggerRepaint?.()
  }

  /** Buildings a floor plan is showing inside: a landmark standing in for one steps aside. */
  private indoors = new Set<string>()

  setIndoorBuildings(refs: Iterable<string>) {
    this.indoors = new Set(refs)
    this.gathering.request()
  }

  private showsIndoors(l: { replaces: string[] }) {
    return this.indoors.size > 0 && l.replaces.some(r => this.indoors.has(r))
  }

  setFlavor(flavor: LandmarkFlavor) {
    this.options.flavor = flavor
    this.map?.triggerRepaint?.()
  }

  onAdd(map: any, gl: WebGL2RenderingContext) {
    this.map = map
    if (import.meta.env.DEV && import.meta.env.VITE_LANDMARK_PREVIEW) {
      void fetch(import.meta.env.VITE_LANDMARK_PREVIEW).then(r => r.json()).then(preview => { if (!this.map) return; this.preview = preview; this.gather() }).catch(error => console.warn('[landmark preview]', error))
    }
    this.draw = new LazyProgram(DRAW_VS, DRAW_FS,
      ['u_matrix', 'u_local', 'u_turn', 'u_colors', 'u_painted', 'u_lightpos', 'u_lightintensity', 'u_mask', 'u_cutoff',
        'u_emissions', 'u_panes', 'u_ground', 'u_bounds', 'u_ground_at', 'u_floor', 'u_node',
        'u_palette', 'u_foliageAlt', 'u_harmony', 'u_harmonyFloor', 'u_harmonyNeutral', 'u_paint_lift', 'u_paint_tone', 'u_height', 'u_crown', 'u_seed', 'u_scale', 'u_opacity', 'u_eye', 'u_ghost',
        'u_occlusion', 'u_band', ...FACADE_UNIFORMS, 'u_sun', ...SUN_SHADOW_UNIFORMS, 'u_lightUv', ...LAMP_LIGHT_UNIFORMS], 'landmarks')
    this.sunDepth = new LazyProgram(DRAW_VS, SUN_DEPTH_FS,
      ['u_matrix', 'u_local', 'u_turn', 'u_mask', 'u_cutoff', 'u_scale', 'u_sun', 'u_emissions',
        'u_ground', 'u_bounds', 'u_ground_at', 'u_floor', 'u_node'], 'landmarks')
    this.seed = new LazyProgram(DRAW_VS, SEED_FS,
      ['u_matrix', 'u_local', 'u_turn', 'u_mask', 'u_cutoff', 'u_scale', 'u_emissions',
        'u_ground', 'u_bounds', 'u_ground_at', 'u_floor', 'u_node'], 'landmarks')
    this.stillness = typeof matchMedia === 'function' ? matchMedia('(prefers-reduced-motion: reduce)') : null
    this.glow = new LazyProgram(GLOW_VS, GLOW_FS,
      ['u_matrix', 'u_local', 'u_points', 'u_radius', 'u_glow', 'u_opacity', 'u_floor'], 'landmarks')
    this.halo = new LazyProgram(HALO_VS, HALO_FS,
      ['u_matrix', 'u_local', 'u_opacity'], 'landmarks')
    for (const p of [this.draw, this.sunDepth, this.seed, this.glow, this.halo]) p.start(gl)
    const vao = gl.createVertexArray()!
    const buffer = gl.createBuffer()!
    gl.bindVertexArray(vao)
    gl.bindBuffer(gl.ARRAY_BUFFER, buffer)
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW)
    gl.enableVertexAttribArray(0)
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0)
    gl.bindVertexArray(null)
    this.quad = { vao, buffer }

    const listen = (event: string, fn: (...args: any[]) => void) => {
      map.on(event, fn)
      this.listeners.push([event, fn])
    }
    // Building tiles count too: they can arrive after the landmark's, and
    // the footprint search has to see them.
    const watched = new Set([this.options.source, ...(this.options.buildings ?? []).map(b => b.source)])
    const tilesChanged = followPaced(map, () => this.map && this.invalidate())
    listen('sourcedata', (e: { sourceId?: string; tile?: unknown }) => {
      if (!e?.sourceId) return
      // Elevation tiles too: a landmark placed before the ground under it
      // loaded was placed at 0.
      if (watched.has(e.sourceId)) tilesChanged()
      else if (e.sourceId === map.getTerrain?.()?.source) {
        // A tile arriving fills its neighbours' borders from its own unfilled ground.
        if (e.tile) this.options.carver?.recarveAround(e.tile)
        this.terrainVersion++
        tilesChanged()
      }
    })
    // A landmark's minzoom or detail zoom is crossed by zooming, which no tile event reports.
    listen('zoomend', () => {
      const z = map.getZoom()
      if (z < this.gatherZoomLow || z >= this.gatherZoomHigh) this.invalidate()
    })
    // Terrain changes the ground every landmark stands on.
    listen('terrain', () => {
      this.terrainVersion++
      this.fills.clear()
      this.invalidate()
    })
    this.invalidate()
  }

  onRemove(map: any, gl: WebGL2RenderingContext) {
    for (const [event, fn] of this.listeners) map.off(event, fn)
    this.listeners = []
    if (this.scheduled) clearTimeout(this.scheduled)
    this.scheduled = 0
    this.gathering.cancel()
    this.lingering++
    this.leaving = []
    this.hiddenFor.clear()
    this.tileJudgements.clear()
    this.gatherZoomLow = Infinity
    this.gatherZoomHigh = -Infinity
    this.terrainVersion = 0
    this.grounds.clear()
    this.fills.clear()
    this.options.carver?.clear(CARVER_OWNER)
    this.bare = null
    for (const model of this.models.values()) release(gl, model)
    this.models.clear()
    this.draw.delete(gl)
    this.sunDepth.delete(gl)
    this.seed.delete(gl)
    this.glow.delete(gl)
    this.halo.delete(gl)
    if (this.quad) {
      gl.deleteVertexArray(this.quad.vao)
      gl.deleteBuffer(this.quad.buffer)
      this.quad = null
    }
    // Give the buildings back, and take the credits down with the models.
    if (this.replaced) this.options.onReplace({ refs: [], featureIds: [] })
    if (this.credited) this.options.onAttribution?.([])
    this.replaced = ''
    this.credited = ''
    this.map = null
  }

  /** What is being drawn, for the console. Dev only. */
  get drawn(): Array<{ id: string; model: string; ready: boolean }> {
    return this.placements.map(p => {
      const drawn = this.drawnModel(p)
      const model = drawn && p.detail && drawn === this.models.get(p.detail.model) ? p.detail.model : p.model
      return { id: p.id, model, ready: this.ready(p.model) }
    })
  }

  /** What the last report hid. Dev only. */
  get hidden(): string {
    return this.replaced
  }

  private invalidate() {
    if (this.scheduled) clearTimeout(this.scheduled)
    this.scheduled = setTimeout(() => {
      this.scheduled = 0
      if (!this.map) return
      this.gather()
    }, SETTLE)
  }

  /**
   * Read the placements the visible tiles hold, start fetching any model not
   * yet asked for, and report which buildings are now replaced.
   *
   * A landmark is sent to every tile its model overhangs, so the same one
   * arrives several times; the id de-duplicates it.
   */
  private gather() {
    this.gathering.request()
  }

  private *gatherSteps(): Generator<void> {
    if (!this.map) return
    const zoom = this.map.getZoom()
    let features = yield* sourceFeatureSteps(this.map, this.options.source, this.options.sourceLayer)
    if (this.preview) features = [...features.filter(f => !this.preview!.supersede?.includes(f?.properties?.id)), ...(this.preview.features ?? [])]
    const terrain = this.groundSampler()
    const previous = new Map(this.placements.map(p => [p.id, p]))
    const minzoom = (l: Landmark) => l.minzoom - (previous.has(l.id) ? MINZOOM_HYSTERESIS : 0)
    const detailed = (l: Landmark) =>
      !!l.detail && zoom >= l.detail.zoom - (previous.get(l.id)?.detailed ? MINZOOM_HYSTERESIS : 0)
    const seen = new Set<string>()
    const wanted: Landmark[] = []
    let zoomLow = -Infinity
    let zoomHigh = Infinity
    let carried = false
    for (const feature of features) {
      const landmark = parseLandmark(feature)
      if (!landmark || seen.has(landmark.id) || this.showsIndoors(landmark)) continue
      const need = minzoom(landmark)
      if (zoom < need) {
        if (need < zoomHigh) zoomHigh = need
        continue
      }
      seen.add(landmark.id)
      wanted.push(landmark)
    }
    // A landmark whose tile is between loads is still there: mid-zoom the
    // old tiles go before the new ones arrive, and the query sees neither.
    const view = this.view()
    for (const p of previous.values()) {
      if (seen.has(p.id) || zoom < minzoom(p) || !view(p) || this.showsIndoors(p)) continue
      seen.add(p.id)
      wanted.push(p)
      carried = true
    }
    // Filled before any is placed, over as many frames as it takes: a big model's fill is a few hundred milliseconds' work.
    for (const landmark of wanted) {
      if (!terrain) break
      yield* this.fill(landmark)
      if (!this.map) return
    }
    const placements: Placement[] = []
    for (const landmark of wanted) {
      const isDetailed = detailed(landmark)
      const leaveZoom = landmark.minzoom - MINZOOM_HYSTERESIS
      if (leaveZoom > zoomLow) zoomLow = leaveZoom
      if (landmark.detail) {
        if (isDetailed) {
          const downZoom = landmark.detail.zoom - MINZOOM_HYSTERESIS
          if (downZoom > zoomLow) zoomLow = downZoom
        } else if (landmark.detail.zoom < zoomHigh) {
          zoomHigh = landmark.detail.zoom
        }
      }
      const prev = previous.get(landmark.id)
      const key = placementKey(landmark)
      const stamp = prev ? this.placementStamp.get(prev) : undefined
      const hasFootprint = Boolean(this.models.get(landmark.model)?.footprint)
      const fill = this.fills.get(key)
      if (
        prev &&
        stamp &&
        stamp.terrainVersion === this.terrainVersion &&
        stamp.hasFootprint === hasFootprint &&
        stamp.fill === fill &&
        prev.detailed === isDetailed &&
        prev.elevation === landmark.elevation &&
        prev.attribution === landmark.attribution &&
        placementKey(prev) === key &&
        sameEntrances(prev.entrances, landmark.entrances) &&
        sameStrings(prev.replaces, landmark.replaces)
      ) {
        placements.push(prev)
        continue
      }
      const placed = this.place(landmark, terrain, isDetailed)
      this.placementStamp.set(placed, { terrainVersion: this.terrainVersion, hasFootprint, fill })
      placements.push(placed)
      yield
      if (!this.map) return
    }
    this.gatherZoomLow = carried ? Infinity : zoomLow
    this.gatherZoomHigh = carried ? -Infinity : zoomHigh
    this.placements = placements
    const cast = placements.map(castKey).join(';')
    if (cast !== this.cast) this.version++
    this.cast = cast
    this.reportSurfaces()
    this.carveFills()
    // The low model is always wanted, detailed or not: it is what stands in
    // until the detail model arrives, and its footprint is what hides the
    // buildings and samples the ground.
    const now = performance.now()
    for (const p of [...this.placements, ...this.leaving]) {
      this.load(p.model, now)
      if (p.detailed) this.load(p.detail!.model, now)
    }
    this.leave([...previous.values()].filter(p => !seen.has(p.id) && this.ready(p.model)), seen)
    yield
    this.contained = yield* this.findContained()
    this.report()
    this.map.triggerRepaint?.()
  }

  /** Whether a point is on screen or near it, with half a screen to spare. */
  private view(): (at: { lng: number; lat: number }) => boolean {
    const bounds = this.map.getBounds?.()
    if (!bounds) return () => true
    const [w, s, e, n] = [bounds.getWest(), bounds.getSouth(), bounds.getEast(), bounds.getNorth()]
    const [dx, dy] = [(e - w) / 2, (n - s) / 2]
    return at => at.lng >= w - dx && at.lng <= e + dx && at.lat >= s - dy && at.lat <= n + dy
  }

  /**
   * Keep drawing landmarks that have just left until the buildings they hid
   * have been laid out again, so the swap back has no gap.
   */
  private leave(gone: Placement[], present: Set<string>) {
    const leaving = [...this.leaving.filter(p => !present.has(p.id) && !gone.some(g => g.id === p.id)), ...gone]
    if (leaving.length !== this.leaving.length || gone.length) this.version++
    this.leaving = leaving
    if (!gone.length) return
    const token = ++this.lingering
    const started = performance.now()
    const check = () => {
      if (token !== this.lingering || !this.map) return
      const sources = (this.options.buildings ?? []).map(b => b.source)
      const loaded = sources.every(id => {
        try {
          return this.map.isSourceLoaded(id)
        } catch {
          return true
        }
      })
      if (loaded || performance.now() - started > LINGER_MS) {
        this.leaving = []
        this.version++
        this.map.triggerRepaint?.()
      } else setTimeout(check, 100)
    }
    // Give the filter change a moment to start the reload it waits on.
    setTimeout(check, 150)
  }

  /**
   * Reads the terrain's height at a point, or null with the terrain off.
   *
   * Straight from the DEM at one zoom rather than `queryTerrainElevation`,
   * which works out the covering tiles on every call — this runs 49 times a
   * landmark. MapLibre answers 0 where the tile at that zoom has not loaded,
   * so it steps down the levels until one has.
   */
  private groundSampler(): ((point: [number, number]) => number) | null {
    const sample = groundSampler(this.map)
    return sample && (([lng, lat]) => sample(lng, lat))
  }

  /**
   * A landmark set on the terrain as it stands now, whole: its origin on the
   * lowest ground it covers, moved by its own ground's offset and
   * then its elevation; see `groundModel`. Until the model has loaded its
   * extent is unknown, so the anchor stands in; the load invalidates and this
   * runs again.
   */
  private place(
    landmark: Landmark,
    sample: ((point: [number, number]) => number) | null,
    detailed: boolean,
  ): Placement {
    const model = this.models.get(landmark.model)
    const footprint = model?.footprint
    let ground = new Float32Array(GROUND_GRID * GROUND_GRID)
    let base = 0
    if (sample) {
      const points = footprint ? groundGrid(landmark, footprint) : [[landmark.lng, landmark.lat] as [number, number]]
      const exaggeration = this.map.getTerrain?.()?.exaggeration ?? 1
      const drawn = this.drawnGround(sample, this.fills.get(placementKey(landmark)), exaggeration)
      const own: ModelGround = footprint && model ? this.modelGround(landmark, model, drawn) : { follows: false }
      const sink = groundSink(own, true)
      const under = (model?.contacts ?? []).map(([x, , z]) => drawn.at(modelToLngLat(landmark, x, z)))
      const grounded = groundModel(points.map(drawn.at), exaggeration, own, landmark.scale, sink, points.map(p => this.bareAt(p)), under)
      base = grounded.lowest + grounded.offset * landmark.scale - sink
      if (footprint) ground = grounded.ground
    }
    const placed: Anchor = { x: 0, y: 0, z: 0, perMetre: 0 }
    project(landmark.lng, landmark.lat, base + landmark.elevation, placed)
    const elevated = elevationGround(landmark.elevation, landmark.scale, !!sample)
    const doors = new Float32Array(landmark.entrances.flat())
    return { ...landmark, placed, origin: base + landmark.elevation, ground, elevated, detailed, doors }
  }

  /**
   * The ground as the terrain draws it, exaggerated: the map's, brought
   * to the fill under the model where its tiles have not been filled yet;
   * and the ground before the fill, raw, where the fill reaches.
   */
  private drawnGround(sample: (point: [number, number]) => number, fill: GroundFill | undefined, exaggeration: number) {
    const filled = (point: [number, number]) => (fill ? fillAt(fill, mercator(point)) : null)
    return {
      at: (point: [number, number]) => {
        const h = sample(point)
        const f = h ? filled(point) : null
        return f === null ? h : laid(fill!, h, f * exaggeration)
      },
      unfilled: (point: [number, number]) => (filled(point) !== null ? this.bareAt(point) : sample(point) / exaggeration || NaN),
    }
  }

  /** The terrain's raw height at a point before any fill, NaN until its tile is in. */
  private bareAt(point: [number, number]): number {
    return this.bareGround()?.ground.at(mercator(point)) ?? NaN
  }

  private bareGround(): TerrainSampler | null {
    const heights = this.options.heights
    this.bare = terrainSampler(
      this.map,
      this.bare,
      () => {
        this.terrainVersion++
        this.invalidate()
      },
      template => (heights && template === TERRAIN_TILES ? heights : undefined),
    )
    return this.bare
  }

  /**
   * Work out the terrain filled under a landmark, a step at a time, once
   * its model and the bare ground round it have loaded. Not under a raised
   * one: nothing of it meets the ground, and the plinth the map does not
   * draw may be the terrain's. Nor under one built on the DEM, whose feet
   * stand on that ground; that waits until its ground is known.
   */
  private *fill(landmark: Landmark): Generator<void> {
    const key = placementKey(landmark)
    const model = this.models.get(landmark.model)
    const coverage = model?.coverage
    if (!this.options.carver || this.fills.has(key) || !model || !coverage || landmark.elevation > 0) return
    if (this.knownGround(landmark, model)?.follows !== false) return
    const bare = this.bareGround()
    if (!bare) return
    const fill = yield* groundFillSteps(coverage, (x, z) => mercator(modelToLngLat(landmark, x, z)), landmark.scale, p => bare.ground.at(p), landmark.fillHoles)
    if (fill) this.fills.set(key, fill)
  }

  /**
   * Hand the fills to the carver, keeping those of landmarks that left the view:
   * dropping one reloads the ground under it, raw for a frame, under the buildings round it.
   */
  private carveFills() {
    const carver = this.options.carver
    if (!carver) return
    this.fills = rememberedFills(this.fills, new Set([...this.placements, ...this.leaving].map(placementKey)))
    carver.set(CARVER_OWNER, new Map([...this.fills].map(([key, fill]) => [key, fillCarving(fill)])))
  }

  /**
   * The ground a placed model was built on: flat, or the terrain. Read off
   * the DEM under its contacts, raw and unfilled — the map's heights come
   * exaggerated — and kept once all of them have loaded at full detail.
   */
  private modelGround(landmark: Landmark, model: Model, ground: { unfilled: (point: [number, number]) => number }): ModelGround {
    const known = this.knownGround(landmark, model)
    if (known) return known
    const contacts = model.contacts ?? []
    return modelGround(contacts, contacts.map(([x, , z]) => ground.unfilled(modelToLngLat(landmark, x, z))), landmark.scale)
  }

  /** The ground a placed model was built on, once the detailed DEM under all its contacts has loaded; null until then. */
  private knownGround(landmark: Landmark, model: Model): ModelGround | null {
    const key = `${landmark.id} ${landmark.model} ${landmark.lng} ${landmark.lat} ${landmark.bearing} ${landmark.scale}`
    const known = this.grounds.get(key)
    if (known) return known
    const contacts = model.contacts
    if (!contacts) return null
    // Kept only from the detailed DEM: the drawn terrain is coarse far from the eye, and read there it can make a model built on the terrain look flat.
    const bare = contacts.map(([x, , z]) => this.bareAt(modelToLngLat(landmark, x, z)))
    if (!bare.every(Number.isFinite)) return null
    const fitted = modelGround(contacts, bare, landmark.scale)
    this.grounds.set(key, fitted)
    return fitted
  }

  /**
   * The model to draw a placement with: its detail model when it is close
   * enough and that has loaded, else its low one — so a landmark crossing the
   * detail zoom keeps its old model on screen until the new one can replace
   * it. Nothing until the low model is in, since that is what decides which
   * buildings make way.
   */
  /**
   * The highest lawn or walkway a drawn landmark lays down over a point, in
   * the terrain's metres, or null: what a tree or a bench OSM maps on a park
   * built over the water stands on, since the terrain under it is the river.
   * From the model drawn there now, so a tree meets the detail model's deck.
   */
  standOn(lng: number, lat: number): number | null {
    let best: number | null = null
    for (const p of this.placements) {
      const model = this.drawnModel(p)
      const surface = model?.surface ?? this.models.get(p.model)?.surface
      if (!surface) continue
      const [x, z] = lngLatToModel(p, lng, lat)
      const y = surfaceHeight(surface, x, z)
      if (y === null) continue
      const h = p.origin + y * p.scale
      if (best === null || h > best) best = h
    }
    return best
  }

  /** What `standOn` answers from, last reported. */
  private surfaces = ''

  /** Tell the objects to stand again when the ground landmarks lay down for them has changed. */
  private reportSurfaces() {
    const key = this.placements
      .flatMap(p => {
        const model = this.drawnModel(p)
        const surface = model?.surface ?? this.models.get(p.model)?.surface
        return surface ? [`${p.id}:${model === this.models.get(p.model) ? 'low' : 'detail'}:${p.origin.toFixed(2)}`] : []
      })
      .join('|')
    if (key === this.surfaces) return
    this.surfaces = key
    this.options.onSurfaces?.()
  }

  private drawnModel(p: Placement): Model | null {
    const low = this.models.get(p.model)
    if (!low?.batches) return null
    const detail = p.detailed ? this.models.get(p.detail!.model) : undefined
    return detail?.batches ? detail : low
  }

  /**
   * Buildings lying wholly on the plan of a landmark that can be drawn —
   * on what its model covers, not merely inside its bounding box.
   *
   * Judged per id across every loaded tile, not per piece: one building can
   * arrive cut into several tiles, and on the basemap one id can stand for
   * many buildings — Planetiler merges every building of the same height in
   * a z14 tile into a single multipolygon. A piece that happens to be clipped
   * down to just the landmark's building says nothing about the rest of that
   * id, and the filter would hide all of it. So an id qualifies only if no
   * loaded piece of it lies outside a landmark.
   */
  private *findContained(): Generator<void, Replaced> {
    const drawn = this.placements
      .map(p => ({ p, coverage: this.models.get(p.model)?.coverage }))
      .filter((d): d is { p: Placement; coverage: Coverage } => !!d.coverage)
    if (!drawn.length) {
      this.hiddenFor.clear()
      return { refs: [], featureIds: [] }
    }
    const reaches: Reach[] = drawn.map(({ p, coverage }) => {
      const { minX, maxX, minZ, maxZ } = coverage.bounds
      const reach = Math.max(-minX, maxX, -minZ, maxZ) * p.scale * 1.5
      return { p, coverage, reach, k: Math.cos((p.lat * Math.PI) / 180) * METERS_PER_DEGREE, id: placementKey(p) }
    })
    // A loaded tile's pieces never change, so a tile is judged against each
    // placement once; reading geometry is the costly part of a query.
    const rank = new Map(reaches.map((r, i) => [r.id, i]))
    const previous = this.tileJudgements
    this.tileJudgements = new Map()
    const candidates = new Set<string | number>(this.hiddenFor.keys())
    const activeTiles: Array<{ inside: Map<number, string[]>; piecesByKey: Map<string | number, number[]> }> = []
    for (const { source, sourceLayer } of this.options.buildings ?? []) {
      const rawTiles = yield* sourceTileFeatureSteps(this.map, source, sourceLayer)
      yield
      let tiles: Map<string, any[]>
      if (this.map.style?.tileManagers?.[source]?.getRenderableIds) {
        tiles = new Map()
        for (const pieces of rawTiles) {
          if (!pieces.length) continue
          const f = pieces[0]
          tiles.set(`${source}/${sourceLayer}/${f._z}/${f._x}/${f._y}`, pieces)
        }
      } else {
        tiles = yield* groupByTile(`${source}/${sourceLayer}`, rawTiles.flat())
      }
      for (const [tile, pieces] of tiles) {
        let judgement = previous.get(tile)
        if (!judgement) {
          const piecesByKey = new Map<string | number, number[]>()
          for (let i = 0; i < pieces.length; i++) {
            const feature = pieces[i]
            const key = sourceLayer === 'building' ? feature.id : feature.properties?.id
            if (key === undefined || key === null) continue
            const list = piecesByKey.get(key)
            if (list) list.push(i)
            else piecesByKey.set(key, [i])
          }
          judgement = { judged: new Set<string>(), inside: new Map<number, string[]>(), piecesByKey }
        }
        this.tileJudgements.set(tile, judgement)
        const fresh = reaches.filter(r => !judgement.judged.has(r.id))
        const bounds = tileBounds(pieces[0])
        const near = bounds ? fresh.filter(r => reachesTile(r, bounds)) : fresh
        if (near.length) {
          for (let i = 0; i < pieces.length; i++) {
            if (i % 32 === 0) yield
            const feature = pieces[i]
            const hits = landmarksUnder(feature, near)
            if (hits.length) judgement.inside.set(i, [...(judgement.inside.get(i) ?? []), ...hits])
          }
        }
        for (const r of fresh) judgement.judged.add(r.id)
        for (const i of judgement.inside.keys()) {
          const feature = pieces[i]
          const key = sourceLayer === 'building' ? feature.id : feature.properties?.id
          if (key !== undefined && key !== null) candidates.add(key)
        }
        activeTiles.push(judgement)
      }
    }
    const verdict = new Map<string | number, string | false>()
    let checked = 0
    for (const key of candidates) {
      if (++checked % 64 === 0) yield
      for (const judgement of activeTiles) {
        const indices = judgement.piecesByKey.get(key)
        if (!indices) continue
        for (const i of indices) {
          let first = Infinity
          for (const id of judgement.inside.get(i) ?? []) first = Math.min(first, rank.get(id) ?? Infinity)
          if (first === Infinity) {
            verdict.set(key, false)
            break
          }
          verdict.set(key, reaches[first].p.id)
        }
        if (verdict.get(key) === false) break
      }
    }
    // A key goes back on show only on evidence: a loaded piece of it outside
    // every landmark, or its landmark gone. One no tile holds right now stays
    // hidden — there is nothing of it to draw, and it will be back.
    const placed = new Set(drawn.map(d => d.p.id))
    for (const [key, landmark] of verdict) {
      if (landmark) this.hiddenFor.set(key, landmark)
      else this.hiddenFor.delete(key)
    }
    for (const [key, landmark] of this.hiddenFor) if (!placed.has(landmark)) this.hiddenFor.delete(key)
    const refs: string[] = []
    const featureIds: number[] = []
    for (const key of this.hiddenFor.keys()) {
      if (typeof key === 'number') featureIds.push(key)
      else refs.push(key)
    }
    return { refs, featureIds }
  }

  /**
   * Tell the caller which buildings the landmarks now stand in for — but not
   * while some of the view's models are still on their way. The caller hides
   * them by filter, and each new filter has MapLibre lay out every building
   * tile again; reporting as each model landed did that once per landmark,
   * nine times over for midtown Manhattan. So the report waits for the last
   * model, or for REPORT_HOLD_MS, whichever is first; meanwhile a model that
   * has arrived stands over its building rather than in its place.
   */
  private reportReplaced() {
    const loading = this.placements.some(p => {
      const model = this.models.get(p.model)
      return !!model && !model.failed && !this.ready(p.model)
    })
    if (loading) {
      const now = performance.now()
      if (this.holding === null) {
        this.holding = now
        // Each arriving model gathers again; this covers one that never does.
        setTimeout(() => this.map && this.invalidate(), REPORT_HOLD_MS)
      }
      if (now - this.holding < REPORT_HOLD_MS) return
    }
    this.holding = null
    const drawn = this.placements.filter(p => this.ready(p.model))
    const refs = [...new Set([...drawn.flatMap(p => p.replaces), ...this.contained.refs])].sort()
    const featureIds = [...new Set(this.contained.featureIds)].sort((a, b) => a - b)
    const key = `${refs.join(' ')}|${featureIds.join(' ')}`
    if (key !== this.replaced) {
      this.replaced = key
      this.options.onReplace({ refs, featureIds })
    }
  }

  /**
   * Hand the caller the refs of every landmark that can actually be drawn,
   * and the credits its models carry — a CC-BY model has to be credited on
   * the map, but only while it is the one on screen.
   */
  private report() {
    this.reportReplaced()
    const drawn = this.placements.filter(p => this.ready(p.model))
    const credits = [...new Set(drawn.flatMap(p => (p.attribution ? [p.attribution] : [])))].sort()
    const credited = credits.join('\n')
    if (credited !== this.credited) {
      this.credited = credited
      this.options.onAttribution?.(credits)
    }
  }

  /** What to draw this frame: the placed landmarks and any still leaving. */
  private drawable(): Placement[] {
    return this.leaving.length ? [...this.placements, ...this.leaving] : this.placements
  }

  private ready(file: string) {
    const model = this.models.get(file)
    return !!(model?.batches || model?.pending)
  }

  private load(file: string, now: number) {
    const known = this.models.get(file)
    if (known) {
      known.used = now
      return
    }
    const model: Model = {
      pending: null, batches: null, footprint: null, used: now, animation: null, pose: null, castPose: null, reach: 0, height: 0, contacts: null, surface: null, halos: null, lights: null, glows: null, kind: 'building',
    }
    this.models.set(file, model)
    void (async () => {
      const response = await fetch(this.preview?.files?.[file] ?? this.options.modelUrl(file))
      if (!response.ok) throw new Error(`${file}: ${response.status}`)
      const glb = parseGlb(await response.arrayBuffer(), { animation: true })
      // Unpremultiplied: a painted window texture is alpha 0 on its panes,
      // and premultiplying would turn every window black by day.
      const images = await Promise.all(glb.primitives.map(p => p.image
        ? createImageBitmap(new Blob([p.image.bytes as BlobPart], { type: p.image.mimeType }), {
          premultiplyAlpha: 'none',
          colorSpaceConversion: 'none',
        })
        : null))
      model.pending = { glb, images }
      // At rest, for a model that moves: the coverage decides which
      // buildings it hides, and the ground is sampled under the footprint,
      // so both are what the model covers as it stands, not all it sweeps.
      model.footprint = { minX: glb.min[0], maxX: glb.max[0], minZ: glb.min[2], maxZ: glb.max[2] }
      model.contacts = groundContacts(glb.primitives, model.footprint)
      model.surface = standingSurface(glb.primitives)
      model.animation = glb.animation
      model.height = glb.max[1]
      model.reach = Math.max(-glb.min[0], glb.max[0], -glb.min[2], glb.max[2], glb.max[1])
      model.coverage = planCoverage(glb, poseGlb(glb, 0))
      const halos = neonHalos(glb.primitives)
      model.kind = glb.primitives.some(p => isWindow(p.material)) ? 'building' : 'other'
      model.halos = halos.length ? { data: packHalos(halos), vao: null, buffer: null } : null
      const pools = landmarkPools(glb.primitives, halos)
      model.lights = pools.length ? { data: pools, pools: null } : null
      const glows = landmarkGlows(glb.primitives)
      model.glows = glows.length ? { data: glows, pools: null } : null
      // Its footprint can now be searched, which the last gather could not.
      this.invalidate()
      this.map?.triggerRepaint?.()
    })().catch(error => {
      // A model that will not load leaves its building standing, which is a
      // complete map. Not retried: the name is content-addressed, so the
      // same request would get the same answer.
      model.failed = true
      this.invalidate()
      console.error('[landmarks]', error)
    })
  }

  /** Move decoded models onto the GPU. Only ever called inside a frame. */
  private upload(gl: WebGL2RenderingContext) {
    this.evict(gl)
    for (const model of this.models.values()) {
      if (!model.pending) continue
      const { glb, images } = model.pending
      const imageOf = new Map(glb.primitives.map((p, i) => [p, images[i]]))
      model.batches = batchPrimitives(glb.primitives).map(batch => {
        const vao = gl.createVertexArray()!
        gl.bindVertexArray(vao)
        const buffers: WebGLBuffer[] = []
        const attribute = (loc: number, data: Float32Array, size: number) => {
          const buffer = gl.createBuffer()!
          buffers.push(buffer)
          gl.bindBuffer(gl.ARRAY_BUFFER, buffer)
          gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW)
          gl.enableVertexAttribArray(loc)
          gl.vertexAttribPointer(loc, size, gl.FLOAT, false, 0, 0)
        }
        attribute(LOC.a_position, batch.position, 3)
        attribute(LOC.a_normal, batch.normal, 3)
        if (batch.uv) attribute(LOC.a_uv, batch.uv, 2)
        attribute(LOC.a_material, batch.material, 1)
        if (batch.floodlight) attribute(LOC.a_floodlight, batch.floodlight, 1)
        const index = gl.createBuffer()!
        buffers.push(index)
        gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, index)
        gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, batch.index, gl.STATIC_DRAW)
        gl.bindVertexArray(null)

        const [p] = batch.primitives
        const image = batch.uv ? imageOf.get(p) : null
        let texture: WebGLTexture | null = null
        if (image) {
          texture = gl.createTexture()
          gl.bindTexture(gl.TEXTURE_2D, texture)
          gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image)
          gl.generateMipmap(gl.TEXTURE_2D)
          gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR)
          gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR)
          gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.REPEAT)
          gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.REPEAT)
          // A facade is almost always seen at a grazing angle on a pitched map,
          // where plain trilinear filtering blurs a window grid to mush long
          // before it is small. Anisotropic filtering keeps it crisp.
          const aniso = gl.getExtension('EXT_texture_filter_anisotropic')
          if (aniso) {
            const max = gl.getParameter(aniso.MAX_TEXTURE_MAX_ANISOTROPY_EXT)
            gl.texParameterf(gl.TEXTURE_2D, aniso.TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8, max))
          }
        }

        // glTF colours are linear and this pipeline writes colour straight to
        // the screen (see `OBJECT_PALETTE`), so convert back to what the
        // model's author picked.
        const srgb = (c: number) => Math.pow(c, 1 / 2.2)
        return {
          vao,
          buffers,
          count: batch.index.length,
          indexType: batch.index.BYTES_PER_ELEMENT === 4 ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT,
          materials: batch.primitives.map(({ color, material }) => ({
            color: [srgb(color[0]), srgb(color[1]), srgb(color[2])] as [number, number, number],
            name: material,
          })),
          texture,
          painted: !!texture && p.alphaMode !== 'MASK',
          // A painted texture is drawn opaque whatever its alpha says: on a
          // facade the alpha is the window mask, not coverage.
          cutoff: texture && p.alphaMode === 'MASK' ? p.alphaCutoff : -1,
          doubleSided: p.doubleSided,
          opacity: batch.opacity,
          node: p.node,
        }
      })
      if (model.halos && this.quad) this.uploadHalos(gl, model.halos, this.quad.buffer)
      for (const image of images) image?.close()
      model.pending = null
      this.version++
      // A detail model with lawns takes over from the low one only once it is on the GPU.
      if (model.surface) this.reportSurfaces()
    }
  }

  private uploadHalos(gl: WebGL2RenderingContext, halos: NonNullable<Model['halos']>, corners: WebGLBuffer) {
    halos.vao = gl.createVertexArray()!
    halos.buffer = gl.createBuffer()!
    gl.bindVertexArray(halos.vao)
    gl.bindBuffer(gl.ARRAY_BUFFER, corners)
    gl.enableVertexAttribArray(0)
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0)
    gl.bindBuffer(gl.ARRAY_BUFFER, halos.buffer)
    gl.bufferData(gl.ARRAY_BUFFER, halos.data, gl.STATIC_DRAW)
    const stride = HALO_FLOATS * 4
    // centre, u, v, colour + margin, strength + disc
    for (const [loc, size, offset] of [[1, 3, 0], [2, 3, 3], [3, 3, 6], [4, 4, 9], [5, 2, 13]]) {
      gl.enableVertexAttribArray(loc)
      gl.vertexAttribPointer(loc, size, gl.FLOAT, false, stride, offset * 4)
      gl.vertexAttribDivisor(loc, 1)
    }
    gl.bindVertexArray(null)
  }

  /**
   * Free the GPU copies of models no placement has wanted for a while. Only
   * uploaded ones: one still downloading is about to be wanted, and one that
   * failed is kept as a marker so it is not asked for again.
   */
  private evict(gl: WebGL2RenderingContext) {
    const now = performance.now()
    if (now - this.evicted < EVICT_EVERY_MS) return
    this.evicted = now
    // Whatever a placement still refers to stays, however long since it was
    // drawn: a detailed landmark leaves its low model idle, but that is the
    // one its footprint and its fallback come from.
    const wanted = new Set(this.drawable().flatMap(p => p.detailed ? [p.model, p.detail!.model] : [p.model]))
    const idle = [...this.models].filter(([file, model]) => model.batches && !wanted.has(file)).sort((a, b) => b[1].used - a[1].used)
    for (const [i, [file, model]] of idle.entries()) {
      if (i < MAX_IDLE_MODELS && now - model.used < EVICT_AFTER_MS) continue
      release(gl, model)
      // Forgotten rather than kept empty, so a return fetches it again —
      // from the HTTP cache, the name being content-addressed.
      this.models.delete(file)
    }
  }

  receiveLights(lights: GroundLights) {
    this.lights = lights
  }

  /** The pools every landmark's lamps and signs throw on the ground, into the map's lamplight. */
  drawLights(gl: WebGL2RenderingContext, frame: OcclusionFrame) {
    if (!this.options.flavor.facade.night) return
    for (const p of this.drawable()) {
      const lights = this.drawnModel(p)?.lights
      if (!lights) continue
      if (!lights.pools) {
        lights.pools = new LightPools()
        lights.pools.set(gl, lights.data)
      }
      lights.pools.draw(gl, anchorMatrix(frame.matrix, p.placed), localMatrix(p.bearing, p.scale), p.scale)
    }
  }

  receiveSun(frame: SunFrame) {
    this.sun = frame
  }

  drawSunDepth(gl: WebGL2RenderingContext, frame: SunFrame) {
    this.upload(gl)
    const placements = this.drawable()
    if (!placements.length) return
    const linked = this.sunDepth.use(gl)
    if (!linked) return
    const { program, u } = linked
    gl.useProgram(program)
    for (const p of placements) {
      const model = this.drawnModel(p)
      if (!model?.batches) continue
      gl.uniformMatrix4fv(u.u_matrix, false, anchorMatrix(frame.light, p.placed))
      gl.uniformMatrix3fv(u.u_local, false, localMatrix(p.bearing, p.scale))
      gl.uniformMatrix3fv(u.u_turn, false, localMatrix(p.bearing, 1))
      this.groundUniforms(gl, u, p)
      this.drawBatches(gl, model.batches, u, false, this.castPoseOf(model), 'opaque')
    }
    gl.bindVertexArray(null)
  }

  /** Draw every landmark's foot for the shading's ground occlusion, mid-pass, as `drawSunDepth`. */
  drawOcclusion(gl: WebGL2RenderingContext, frame: OcclusionFrame) {
    this.upload(gl)
    const placements = this.drawable()
    if (!placements.length) return
    const linked = this.seed.use(gl)
    if (!linked) return
    const { program, u } = linked
    gl.useProgram(program)
    gl.disable(gl.CULL_FACE)
    // The lowest part over a point of the ground is the one that closes it in.
    gl.enable(gl.BLEND)
    gl.blendEquation(gl.MAX)
    for (const p of placements) {
      const model = this.drawnModel(p)
      if (!model?.batches) continue
      gl.uniformMatrix4fv(u.u_matrix, false, anchorMatrix(frame.matrix, p.placed))
      gl.uniformMatrix3fv(u.u_local, false, localMatrix(p.bearing, p.scale))
      gl.uniformMatrix3fv(u.u_turn, false, localMatrix(p.bearing, 1))
      gl.uniform1f(u.u_scale, p.scale)
      this.groundUniforms(gl, u, p)
      this.drawBatches(gl, model.batches, u, false, this.castPoseOf(model), 'opaque')
    }
    gl.blendEquation(gl.FUNC_ADD)
    gl.disable(gl.BLEND)
    gl.bindVertexArray(null)
  }

  render(gl: WebGL2RenderingContext, args: any) {
    this.upload(gl)
    this.options.carver?.carveTiles()
    const placements = this.drawable()
    if (!placements.length || this.opacity <= 0) return this.restore()

    const matrix = args?.defaultProjectionData?.mainMatrix ?? args?.modelViewProjectionMatrix ?? args
    const range: [number, number] | undefined = args?.depthRangeFor3D
    const linked = this.draw.use(gl)
    if (!linked) {
      this.map.triggerRepaint()
      return this.restore()
    }
    const light = this.light()
    const { program, u } = linked

    gl.useProgram(program)
    gl.enable(gl.DEPTH_TEST)
    gl.depthFunc(gl.LEQUAL)
    gl.depthMask(this.opacity >= 1)
    gl.uniform1f(u.u_ghost, this.opacity)
    if (range) gl.depthRange(range[0], range[1])
    // Opaque but for the wires, whose coverage is their alpha; they come last in their model.
    gl.enable(gl.BLEND)
    gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ONE, gl.ONE_MINUS_SRC_ALPHA)
    gl.disable(gl.STENCIL_TEST)
    gl.cullFace(gl.BACK)
    // Counter-clockwise, unlike `ObjectLayer`. That layer mirrors its models
    // north-south on the way into the map (harmless for a tree) and so has to
    // flip the winding back; this one places a model the way it really
    // stands, which is what a tower with a front and a back needs, and the
    // authored winding survives. See `localMatrix` and its test.
    gl.frontFace(gl.CCW)

    gl.uniform3fv(u.u_lightpos, light.position)
    gl.uniform1f(u.u_lightintensity, light.intensity)
    const flavor = this.options.flavor
    gl.uniform1f(u.u_harmonyFloor, flavor.harmonyFloor)
    gl.uniform1f(u.u_harmonyNeutral, flavor.harmonyNeutral)
    const sun = this.sun
    this.sun = null
    bindSun(gl, u, sun)
    const lights = this.lights
    this.lights = null
    bindLights(gl, u, lights)
    setFacadeUniforms(gl, u, flavor.facade)
    const shade = liveBuildingShade()
    gl.uniform1f(u.u_occlusion, shade?.enabled ? shade.strength : 0)
    gl.uniform1f(u.u_band, Math.max(0.01, shade?.band ?? 1))

    gl.uniform1f(u.u_opacity, 1)

    const now = performance.now()
    let moving = false
    const onScreen = this.onScreen()
    const seen: Placement[] = []
    const glazed: Array<[Placement, Model]> = []
    const place = (p: Placement, model: Model) => {
      const anchored = anchorMatrix(matrix, p.placed)
      gl.uniformMatrix4fv(u.u_matrix, false, anchored)
      gl.uniform3fv(u.u_eye, eyeOf(anchored))
      gl.uniformMatrix3fv(u.u_local, false, localMatrix(p.bearing, p.scale))
      gl.uniformMatrix3fv(u.u_turn, false, localMatrix(p.bearing, 1))
      this.groundUniforms(gl, u, p)
      const height = model.height * p.scale
      gl.uniform1f(u.u_height, height)
      gl.uniform1f(u.u_crown, height > CROWN_MIN_HEIGHT ? CROWN_SHARE : 0)
      const seed = seedOf(p.id)
      gl.uniform1f(u.u_seed, seed)
      gl.uniform3fv(u.u_palette, paletteFor(flavor, seed))
      gl.uniform3fv(u.u_foliageAlt, flavor.surfaces.foliageAlt)
      gl.uniform1f(u.u_harmony, flavor.harmony[model.kind])
      gl.uniform1f(u.u_paint_lift, flavor.lift[model.kind])
      gl.uniform1f(u.u_paint_tone, flavor.tone[model.kind])
      gl.uniform1f(u.u_scale, p.scale)
      if (sun) gl.uniformMatrix4fv(u.u_sun, false, anchorMatrix(sun.light, p.placed))
      if (lights) gl.uniformMatrix4fv(u.u_lightUv, false, anchorMatrix(lights.uv, p.placed))
    }
    for (const p of placements) {
      const model = this.drawnModel(p)
      if (!model?.batches) continue
      model.used = now
      // Out of sight, a model costs a few dozen calls a frame for nothing; its shadow is cast from the sun's map.
      if (!onScreen(p, model.reach)) continue
      seen.push(p)
      place(p, model)
      const pose = this.poseOf(model, now)
      this.drawBatches(gl, model.batches, u, true, pose, 'opaque')
      if (model.batches.some(b => b.opacity < 1)) glazed.push([p, model])
      if (pose && !this.stillness?.matches) moving = true
    }
    if (glazed.length) this.drawGlass(gl, u, glazed, place, now)
    if (this.options.flavor.facade.night) {
      this.drawEntrances(gl, matrix, seen)
      this.drawHalos(gl, matrix, seen)
      this.drawLampGlows(gl, matrix, seen, args.fov)
    }
    gl.bindVertexArray(null)
    this.restore()
    this.moving = moving
    // Something on screen is moving, so ask for the next frame. Only then:
    // a map with nothing turning in view stays idle between gestures.
    if (moving) this.map.triggerRepaint?.()
  }

  /**
   * A model's moving parts as they stand now, looping, or held at t = 0 for
   * someone who has asked for less motion. Shared by every placement of the
   * model, and by its shadow, within a frame.
   */
  private poseOf(model: Model, now = performance.now(), held: 'pose' | 'castPose' = 'pose'): Map<number, Float32Array> | null {
    if (!model.animation) return null
    const at = this.stillness?.matches ? 0 : now / 1000
    if (model[held]?.at !== at) model[held] = { at, nodes: poseGlb(model, at) ?? new Map() }
    return model[held]!.nodes
  }

  private castPoseOf(model: Model) {
    return this.poseOf(model, Math.floor(performance.now() / CAST_POSE_MS) * CAST_POSE_MS, 'castPose')
  }

  /**
   * Whether a placement can be seen, with its model's reach to spare —
   * sideways, and up, which on a pitched map can bring a tall model's top
   * into view while its anchor is below the bottom edge: the more the tilt,
   * the farther below.
   */
  private onScreen(): (p: Placement, reach: number) => boolean {
    const bounds = this.map.getBounds?.()
    if (!bounds) return () => true
    const [w, s, e, n] = [bounds.getWest(), bounds.getSouth(), bounds.getEast(), bounds.getNorth()]
    const lean = 1 + Math.tan((Math.min(this.map.getPitch?.() ?? 0, 85) * Math.PI) / 180)
    return (p, reach) => {
      const metres = reach * p.scale * lean
      const dLat = metres / 110574
      const dLng = metres / (METERS_PER_DEGREE * Math.max(0.01, Math.cos((p.lat * Math.PI) / 180)))
      return p.lng >= w - dLng && p.lng <= e + dLng && p.lat >= s - dLat && p.lat <= n + dLat
    }
  }

  /**
   * The terrain under a placement, for GROUND. Always over the low model's
   * footprint, whichever model is drawn: the two share a frame and bounds,
   * and the ground was sampled over that one.
   */
  private groundUniforms(gl: WebGL2RenderingContext, u: Record<string, WebGLUniformLocation | null>, p: Placement) {
    const f = this.models.get(p.model)?.footprint
    gl.uniform1fv(u.u_ground, p.ground)
    gl.uniform4f(u.u_bounds, f?.minX ?? 0, f?.minZ ?? 0, f?.maxX ?? 1, f?.maxZ ?? 1)
    gl.uniform1f(u.u_ground_at, p.elevated.groundAt)
    gl.uniform1f(u.u_floor, p.elevated.floor)
  }

  /**
   * Translucent glass, after every opaque model so what is behind and inside
   * it is already drawn. It tests depth but does not write it, so glass never
   * hides glass; within a model its back faces go first and its front faces
   * over them, which is the right order for a glass box seen from anywhere.
   * Models are taken farthest first. The draw program and the frame's
   * uniforms are still bound from the opaque pass.
   */
  private drawGlass(
    gl: WebGL2RenderingContext,
    u: Uniforms<string>,
    glazed: Array<[Placement, Model]>,
    place: (p: Placement, model: Model) => void,
    now: number,
  ) {
    const centre = this.map.getCenter?.()
    if (centre) {
      const away = (p: Placement) => (p.lng - centre.lng) ** 2 + (p.lat - centre.lat) ** 2
      glazed.sort((a, b) => away(b[0]) - away(a[0]))
    }
    gl.depthMask(false)
    gl.enable(gl.CULL_FACE)
    for (const [p, model] of glazed) {
      place(p, model)
      const pose = this.poseOf(model, now)
      for (const side of [gl.FRONT, gl.BACK]) {
        gl.cullFace(side)
        this.drawBatches(gl, model.batches!, u, true, pose, side === gl.FRONT ? 'glass-back' : 'glass-front')
      }
    }
    gl.cullFace(gl.BACK)
    gl.depthMask(true)
    gl.uniform1f(u.u_opacity, 1)
  }

  /**
   * The glow pooled in front of every lit doorway, after the models so it
   * is hidden by whatever stands in front of it. Additive and without depth
   * writes, so glows overlap without sorting and never hide anything.
   */
  private drawEntrances(gl: WebGL2RenderingContext, matrix: ArrayLike<number>, placements: Placement[]) {
    const lit = placements.filter(p => p.doors.length && this.drawnModel(p))
    if (!lit.length || !this.quad) return
    const linked = this.glow.use(gl)
    if (!linked) return
    const { program, u } = linked
    gl.useProgram(program)
    gl.disable(gl.CULL_FACE)
    gl.enable(gl.BLEND)
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE)
    gl.depthMask(false)
    gl.uniform3fv(u.u_glow, ENTRANCE_GLOW.color)
    gl.uniform1f(u.u_opacity, ENTRANCE_GLOW.opacity)
    gl.uniform1f(u.u_radius, GLOW_RADIUS)
    gl.bindVertexArray(this.quad.vao)
    for (const p of lit) {
      gl.uniformMatrix4fv(u.u_matrix, false, anchorMatrix(matrix, p.placed))
      gl.uniformMatrix3fv(u.u_local, false, localMatrix(p.bearing, p.scale))
      this.groundUniforms(gl, u, p)
      gl.uniform3fv(u.u_points, p.doors)
      gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, p.doors.length / 3)
    }
    gl.depthMask(true)
    gl.disable(gl.BLEND)
  }

  /** The glow round every lamp, as the signs' glow is. */
  private drawLampGlows(gl: WebGL2RenderingContext, matrix: ArrayLike<number>, placements: Placement[], fov: number) {
    const billboard = billboardScale({ zoom: this.map.getZoom(), fov, width: gl.drawingBufferWidth, height: gl.drawingBufferHeight })
    gl.disable(gl.CULL_FACE)
    gl.enable(gl.BLEND)
    gl.blendFunc(gl.ONE, gl.ONE)
    gl.depthMask(false)
    for (const p of placements) {
      const glows = this.drawnModel(p)?.glows
      if (!glows) continue
      if (!glows.pools) {
        glows.pools = new LightPools()
        glows.pools.set(gl, glows.data)
      }
      glows.pools.draw(gl, anchorMatrix(matrix, p.placed), localMatrix(p.bearing, p.scale), p.scale * p.placed.perMetre, billboard)
    }
    gl.depthMask(true)
    gl.disable(gl.BLEND)
  }

  /** Every lit sign's glow, after the models and as the doors' glow is: additive, tested against depth, never writing it. */
  private drawHalos(gl: WebGL2RenderingContext, matrix: ArrayLike<number>, placements: Placement[]) {
    const lit = placements.flatMap(p => {
      const halos = this.drawnModel(p)?.halos
      return halos?.vao ? [[p, halos] as const] : []
    })
    if (!lit.length) return
    const linked = this.halo.use(gl)
    if (!linked) return
    const { program, u } = linked
    gl.useProgram(program)
    gl.disable(gl.CULL_FACE)
    gl.enable(gl.BLEND)
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE)
    gl.depthMask(false)
    gl.uniform1f(u.u_opacity, NEON_HALO.opacity)
    for (const [p, halos] of lit) {
      gl.uniformMatrix4fv(u.u_matrix, false, anchorMatrix(matrix, p.placed))
      gl.uniformMatrix3fv(u.u_local, false, localMatrix(p.bearing, p.scale))
      this.groundUniforms(gl, u, p)
      gl.bindVertexArray(halos.vao)
      gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, halos.data.length / HALO_FLOATS)
    }
    gl.depthMask(true)
    gl.disable(gl.BLEND)
  }

  private drawBatches(
    gl: WebGL2RenderingContext,
    batches: Batch[],
    u: Record<string, WebGLUniformLocation | null>,
    shaded: boolean,
    pose: Map<number, Float32Array> | null,
    /**
     * Which batches: the opaque ones (all a shadow is cast by), or the glass
     * with the caller's culling, its far side first; see `drawGlass`.
     */
    pass: 'opaque' | 'glass-back' | 'glass-front',
  ) {
    let node: Float32Array | null = null
    // What a batch without floodlights reads, its attribute array being off.
    gl.vertexAttrib1f(LOC.a_floodlight, 0)
    for (const batch of batches) {
      if ((batch.opacity < 1) !== (pass !== 'opaque')) continue
      // A single-sided pane has no far side to show.
      if (pass === 'glass-back' && !batch.doubleSided) continue
      // Set only when it changes: a static model sets the identity once.
      const at = (batch.node >= 0 && pose?.get(batch.node)) || IDENTITY_MATRIX
      if (at !== node) gl.uniformMatrix4fv(u.u_node, false, (node = at))
      const lit = this.lighting(batch)
      gl.uniform4fv(u.u_emissions, lit.emissions)
      if (shaded && pass === 'opaque') {
        if (batch.doubleSided) gl.disable(gl.CULL_FACE)
        else gl.enable(gl.CULL_FACE)
      }
      if (shaded) {
        if (pass !== 'opaque') gl.uniform1f(u.u_opacity, batch.opacity)
        gl.uniform3fv(u.u_colors, lit.colors)
        gl.uniform1f(u.u_painted, batch.painted ? 1 : 0)
        // Only a painted window knows where its panes are; any other window
        // is glass all over. A painted batch is always a single primitive.
        gl.uniform1f(u.u_panes, batch.painted && isWindow(batch.materials[0].name) ? 1 : 0)
      }
      gl.uniform1f(u.u_cutoff, batch.cutoff)
      if (batch.texture) {
        gl.activeTexture(gl.TEXTURE0)
        gl.bindTexture(gl.TEXTURE_2D, batch.texture)
        gl.uniform1i(u.u_mask, 0)
      }
      gl.bindVertexArray(batch.vao)
      gl.drawElements(gl.TRIANGLES, batch.count, batch.indexType, 0)
    }
  }

  /** A batch's colour and emission tables for the current flavour, kept until it changes. */
  private lighting(batch: Batch & { lit?: BatchLighting }): BatchLighting {
    const flavor = this.options.flavor
    const night = flavor.facade.night > 0
    if (batch.lit?.flavor === flavor) return batch.lit
    const colors = new Float32Array(batch.materials.length * 3)
    // Linear emission, and in w the material's role.
    const emissions = new Float32Array(batch.materials.length * 4)
    batch.materials.forEach(({ color, name }, i) => {
      colors.set(materialColor(name, color, flavor.surfaces), i * 3)
      const light = materialEmission(name, night)
      const k = light?.intensity ?? 0
      const glow = light?.glow ?? [0, 0, 0]
      emissions.set([Math.pow(glow[0], 2.2) * k, Math.pow(glow[1], 2.2) * k, Math.pow(glow[2], 2.2) * k, materialRole(name)], i * 4)
    })
    return (batch.lit = { flavor, colors, emissions })
  }

  /** MapLibre caches GL state; tell it what we touched. See `ObjectLayer.render`. */
  private restore() {
    const context = this.map?.painter?.context
    if (!context) return
    for (const key of ['program', 'bindVertexBuffer', 'bindElementBuffer', 'bindVertexArray',
      'depthMask', 'depthFunc', 'depthRange', 'blend', 'blendFunc', 'cullFace', 'cullFaceSide', 'frontFace',
      'activeTexture', 'bindTexture', 'stencilTest'])
      if (context[key]) context[key].dirty = true
  }

  /**
   * The style light as the building shader sees it: cartesian, in the tile
   * frame, turned with the camera when it is anchored to the viewport.
   */
  private light(): { position: [number, number, number]; intensity: number } {
    return styleLight(this.map)
  }
}

/** Hand a model's buffers and textures back to the GPU. */
function release(gl: WebGL2RenderingContext, model: Model) {
  for (const p of model.batches ?? []) {
    gl.deleteVertexArray(p.vao)
    for (const b of p.buffers) gl.deleteBuffer(b)
    if (p.texture) gl.deleteTexture(p.texture)
  }
  model.batches = null
  if (model.halos?.vao) {
    gl.deleteVertexArray(model.halos.vao)
    gl.deleteBuffer(model.halos.buffer)
    model.halos.vao = model.halos.buffer = null
  }
  model.lights?.pools?.delete(gl)
  if (model.lights) model.lights.pools = null
  model.glows?.pools?.delete(gl)
  if (model.glows) model.glows.pools = null
  for (const image of model.pending?.images ?? []) image?.close()
  model.pending = null
}

