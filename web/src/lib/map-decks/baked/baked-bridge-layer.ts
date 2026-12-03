import type { DeckPalette, DeckSources, RouteSpan } from '../deck.types'
import { styleLight } from '@/lib/map/lighting/style-light'
import { tileZoomFrame } from '../tile-zoom'
import { ghostBlend } from '@/lib/map/lighting/ghost-blend'
import { programReady } from '@/lib/map/rendering/gl-program'
import { bindMesh, deleteMesh, eyeOf, linkMeshProgram, uploadMesh, useMeshProgram, type MeshBuffers } from '../mesh-program'
import { MeshShadow } from '../mesh-shadow'
import {
  mercator,
  metresPerUnit,
  boundsOf,
  meets,
  holds,
  linesOf,
} from '@/lib/map-decks/deck-geometry'
import { standing, underWay, runsWith } from '@/lib/map-decks/deck-surface'
import { parseLine } from '@/lib/map-decks/deck-tile-parse'
import { TOUCHDOWN, BOX_MIN, deckMeshOut } from '@/lib/map-decks/deck-mesh'
import { type Mesh, type Point, type Bounds } from '@/lib/map-decks/deck.types'
import { translate } from '@/lib/map/rendering/matrix'
import { HD_FADE } from '@/lib/map-style/road-markings'
import { liveBuildingShade } from '@/lib/map/lighting/building-shade'
import type { GroundOcclusion, SunFrame } from '@/lib/map/lighting/sun-shadow'
import { queryFeatures } from '../map-query'
import { routeOverlay } from './route-overlay'
import { BRIDGE_MESH_FILE, gpuBytes, MATERIALS, type BakedMesh, type MeshGeometry } from './mesh-file'
import { INDEX_ZOOM, indexTiles, parseIndex } from './mesh-index'
import { decodeMesh, decodeTilePieces, DecoderLost } from './mesh-decoder'
import { deckField, type DeckPiece } from './deck-tile'
import { deckCover } from './cover'
import { deckFootprints } from '../footprints'
import { onViewSettled } from '@/lib/map/camera/view-settled'

const MIN_LINE_PX = 1
const RAILS_FROM = 17.5
const MAX_BYTES = 96 * 1024 * 1024
/** Meshes fetched at once: each waits on the main thread between its steps, so a deep queue keeps the network busy through long frames. */
const MAX_REQUESTS = 12
/** Bytes of decoded meshes kept for decks not yet wanted. */
const MAX_DECODED = 48 * 1024 * 1024
/** Milliseconds of mesh uploads one frame may spend, so a burst of arrivals draws within a few frames without a long one. */
const UPLOAD_BUDGET_MS = 4
/** Milliseconds a frame may spend on the view's own tile pieces once the decks cover: a tile's decks land within a frame or two. */
const TILE_UPLOAD_BUDGET_MS = 12
const LOAD_TIMEOUT_MS = 30_000
/** Milliseconds between view syncs while the camera moves, so meshes load before it stops. */
const MOVING_SYNC_MS = 250
const TILE_SYNC_MS = 100
/** Milliseconds before a tile whose pieces failed is read again. */
const TILE_RETRY_MS = 10_000
const REBUILD_MS = 300
/** A route source's tiles land one by one: lay the route over the decks once they settle. */
const ROUTE_SYNC_MS = 250

type Stand = NonNullable<ReturnType<typeof standing>>
type Part = { data: Pick<BakedMesh, 'origin' | 'ranges' | 'stands' | 'under' | 'tracks'>; buffers: MeshBuffers; shadow: MeshShadow; bytes: number; bounds: Bounds | null; /** Where its vertices lie, for leaving it undrawn out of sight; null draws it always. */ extent: Bounds | null }

export class BakedBridgeLayer {
  readonly id = 'map-decks'
  readonly type = 'custom' as const
  readonly renderingMode = '3d' as const
  version = 0
  onBuilt?: () => void
  /** The decks stand in for the flat bridges: drawn, with the flat layers muted under them. */
  covered = false
  private pending = new Map<string, { data: BakedMesh; bytes: number }>()
  private routePending: { mesh: Mesh; origin: Point } | null = null
  private route: Part | null = null
  private routeDirty = true
  private routeSources: string[] = []
  private travelled = -1
  private notifyPending = false
  /** Below 1 the decks draw see-through, as the buildings do over an indoor basement. */
  private opacity = 1

  setOpacity(opacity: number) {
    this.opacity = opacity
    this.map?.triggerRepaint?.()
  }

  /** Off, the decks only answer where they stand, for labels laid over a mesh that has its own bridges. */
  private drawn = true
  setDrawn(drawn: boolean) {
    if (drawn === this.drawn) return
    this.drawn = drawn
    this.map?.triggerRepaint?.()
  }

  private map: any
  private gl!: WebGL2RenderingContext
  private shadows = new MeshShadow()
  private program!: WebGLProgram
  private colors: Float32Array
  private parts = new Map<string, Part>()
  /** The parts by the grid cells their stands cover, so a point looks only at the ones near it; rebuilt when a part comes, goes or moves. */
  private partGrid: { cells: Map<number, Array<[string, Part]>>; anywhere: Array<[string, Part]> } | null = null
  private wanted = new Set<string>()
  /** The wanted meshes inside the view itself rather than its margin: the decks cover once these are drawn. */
  private inView = new Set<string>()
  private requests = new Map<string, AbortController>()
  /** Meshes decoded before the detail tiles ask for them. */
  private decoded = new Map<string, { data: BakedMesh; bytes: number }>()
  private decodedBytes = 0
  /** Tile indexes by `x/y`: in flight, or read into `indexed`. */
  private indexes = new Map<string, AbortController | Array<{ file: string; bounds: Bounds }>>()
  private indexed = new Map<string, Bounds>()
  /** Meshes the indexes say the view will want, fetched while its detail tiles load: nearest first, those in view itself flagged. */
  private ahead: string[] = []
  private aheadInView = new Set<string>()
  private lastView: { view: Bounds; core: Bounds; center: Point } | null = null
  private failed = new Set<string>()
  private indexWarned = false
  /** Detail tiles in view at a deck zoom whose pieces are not decoded yet. */
  private waitingTiles = new Set<string>()
  private scheduled?: ReturnType<typeof setTimeout>
  private stopSettled?: () => void
  private tileSync?: ReturnType<typeof setTimeout>
  private rebuildTimer?: ReturnType<typeof setTimeout>
  private routeSyncTimer?: ReturnType<typeof setTimeout>
  private sun: SunFrame | null = null
  private occlusion: GroundOcclusion | null = null
  private bytes = 0
  private bounds = new Map<string, Bounds>()
  private displayed = ''
  private missing = false
  private settled = false
  private lastSync = 0
  /**
   * Whether deck pieces arrive inside the detail tiles (barrelman answers `decks=1`): null until a tile at a deck
   * zoom has said, false where they do not, and the meshes are then fetched per deck as before.
   */
  private tileMode: boolean | null = null
  /** Each detail tile's pieces by `z/x/y`: their part ids, once decoded. */
  private tilePieces = new Map<string, string[]>()
  /** Raw tile data already read, as MapLibre reports a tile again for other reasons. */
  private tilesRead = new WeakSet<ArrayBuffer>()
  /** Reads started alongside MapLibre's own load of a tile, by the deck-zoom tile, with how many loading tiles they serve. */
  private readAhead = new Map<string, Alongside>()
  /** The read alongside each loading tile holds. */
  private alongside = new WeakMap<object, Alongside>()
  /** Reads in flight by tile, the newest one's token. */
  private tileTokens = new Map<string, number>()
  private tileReads = 0
  /** When a tile's pieces last failed to load, and how many times in a row: each retry waits twice as long. */
  private tileFailures = new Map<string, { at: number; count: number }>()
  /** Tiles fetched afresh after a failure: MapLibre's own copy of them may be the bad one. */
  private refetched = new Set<string>()
  /** The deck-zoom tiles drawn for the view. */
  private drawnTiles = new Set<string>()
  private tilesFailed = false
  private retryTimer?: ReturnType<typeof setTimeout>
  /** Bumped as pieces' surfaces arrive after them, so what stands on the decks is placed again. */
  private surfaces = 0
  /** The parts drawn, in order, as of the wanted set and part count it was worked out for. */
  private drawOrder: { parts: number; wanted: Set<string>; ids: string[] } | null = null
  /** DEV only: meshes baked from a local fixture, drawn wherever they meet the view, whatever the tiles hold. */
  private preview: Array<{ url: string; bounds: Bounds }> | null = null

  constructor(private sources: DeckSources, palette: DeckPalette) {
    this.colors = new Float32Array(MATERIALS.flatMap(name => palette[name]))
  }
  setPalette(palette: DeckPalette) {
    this.colors = new Float32Array(MATERIALS.flatMap(name => palette[name]))
    this.map?.triggerRepaint()
  }
  get shadowVersion() { return this.version }
  receiveSun(frame: SunFrame) { this.sun = frame }
  receiveOcclusion(occlusion: GroundOcclusion) { this.occlusion = occlusion }
  drawSunDepth(gl: WebGL2RenderingContext, frame: SunFrame) {
    if (this.covered && this.drawn) for (const [id, part] of this.parts) if (this.wanted.has(id)) part.shadow.drawSunDepth(gl, frame, this.exaggeration())
  }
  /**
   * Whether the decks resident are drawn. Pieces from tiles draw as their tile lands, before the view's decks cover and the
   * flat bridges are muted under them, unless the view cannot cover; meshes fetched per deck wait to cover together.
   */
  private get drawing() {
    return this.covered || (!!this.tileMode && !this.missing && !this.tilesFailed)
  }
  private exaggeration() { return this.map?.getTerrain?.()?.exaggeration ?? 1 }
  private routesChanged = () => {
    const sources = this.sources.routes()
    if (sources.join(',') === this.routeSources.join(',')) return
    this.routeSources = sources
    this.routeDirty = true
    this.syncRoute()
  }
  private changed = (event?: { sourceId?: string; isSourceLoaded?: boolean; tile?: any }) => {
    if (!event?.sourceId) this.failed.clear()
    if (event?.tile && event.sourceId === this.sources.profiles?.source) {
      this.takeTile(event.tile)
      this.showTile(event.tile)
    }
    // The ids as of the last styledata: listing them serialises the whole style, too slow for every tile.
    if (event?.sourceId && this.routeSources.includes(event.sourceId)) {
      this.routeDirty = true
      this.routeSyncTimer ??= setTimeout(() => { this.routeSyncTimer = undefined; this.syncRoute() }, ROUTE_SYNC_MS)
      return
    }
    if (event?.sourceId && event.sourceId !== this.sources.profiles?.source) return
    // Each tile as it lands, at most every TILE_SYNC_MS: its decks' meshes are often decoded already.
    if (event?.sourceId && !event.isSourceLoaded) {
      this.tileSync ??= setTimeout(() => { this.tileSync = undefined; this.sync() }, TILE_SYNC_MS)
      return
    }
    clearTimeout(this.scheduled)
    this.scheduled = setTimeout(() => this.sync(), 0)
  }
  /**
   * A detail tile starts loading: its deck pieces (or, past the deck zooms, its ancestor's) are read alongside, from the
   * response MapLibre's own fetch puts in the HTTP cache, so they decode while MapLibre parses the tile rather than after.
   */
  private loading = (event: { sourceId?: string; tile?: any }) => {
    if (event.sourceId === this.sources.profiles?.source) this.readAlongside(event.tile)
  }
  /** Read a loading tile's pieces alongside MapLibre's own fetch of it, once per tile. */
  private readAlongside(tile: any) {
    const id = tile?.tileID?.canonical
    if (!id || id.z < DECK_TILE_ZOOMS.min || this.alongside.has(tile) || !this.expectsTiles() || this.tileMode === false) return
    // WebKit fetches the same tile twice rather than share one response: there the pieces are read once MapLibre has the tile.
    if (id.z <= DECK_TILE_ZOOMS.max && !sharesFetches()) return
    const key = deckTileOf(id)
    let entry = this.readAhead.get(key)
    if (!entry) {
      const controller = new AbortController()
      const token = this.readTile(key, controller.signal)
      if (token === null) return
      entry = { key, token, controller, users: 0 }
      this.readAhead.set(key, entry)
    }
    entry.users++
    this.alongside.set(tile, entry)
  }
  /** MapLibre dropped a tile before it loaded: the read alongside it stops once no tile it serves is loading. */
  private aborted = (event: { sourceId?: string; tile?: any }) => {
    if (event.sourceId === this.sources.profiles?.source) this.release(event.tile, true)
  }
  /** A tile done loading, or dropped (`abort`): it lets go of the read alongside it, which ends once no loading tile holds it. */
  private release(tile: any, abort: boolean): Alongside | null {
    const entry = tile && this.alongside.get(tile)
    if (!entry) return null
    this.alongside.delete(tile)
    if (--entry.users > 0) return entry
    if (this.readAhead.get(entry.key) === entry) this.readAhead.delete(entry.key)
    if (abort && this.tileTokens.get(entry.key) === entry.token) {
      entry.controller.abort()
      this.tileTokens.delete(entry.key)
    }
    return entry
  }
  private moving = () => {
    if (performance.now() - this.lastSync < MOVING_SYNC_MS) return
    this.lastSync = performance.now()
    this.sync()
  }
  onAdd(map: any, gl: WebGL2RenderingContext) {
    this.map = map
    this.gl = gl
    this.program = linkMeshProgram(gl, true)
    this.shadows.prepare(gl)
    map.on('sourcedata', this.changed)
    map.on('sourcedataloading', this.loading)
    map.on('sourcedataabort', this.aborted)
    this.stopSettled = onViewSettled(map, this.changed)
    map.on('move', this.moving)
    map.on('terrain', this.changed)
    map.on('styledata', this.routesChanged)
    this.routeSources = this.sources.routes()
    if (import.meta.env.DEV && import.meta.env.VITE_BRIDGE_MESH_MANIFEST) {
      void fetch(import.meta.env.VITE_BRIDGE_MESH_MANIFEST).then(r => r.json()).then(manifest => { this.preview = manifest; this.changed() }).catch(error => console.warn('[bridge preview]', error))
    }
    this.changed()
  }
  onRemove(map: any, gl: WebGL2RenderingContext) {
    map.off('sourcedata', this.changed)
    map.off('sourcedataloading', this.loading)
    map.off('sourcedataabort', this.aborted)
    this.stopSettled?.()
    map.off('move', this.moving)
    map.off('terrain', this.changed)
    map.off('styledata', this.routesChanged)
    clearTimeout(this.scheduled)
    clearTimeout(this.tileSync)
    this.tileSync = undefined
    clearTimeout(this.rebuildTimer)
    this.rebuildTimer = undefined
    clearTimeout(this.routeSyncTimer)
    this.routeSyncTimer = undefined
    for (const request of this.requests.values()) request.abort()
    this.requests.clear()
    for (const index of this.indexes.values()) if (index instanceof AbortController) index.abort()
    this.indexes.clear()
    this.indexed.clear()
    this.ahead = []
    this.aheadInView = new Set()
    this.lastView = null
    this.decoded.clear()
    this.decodedBytes = 0
    this.pending.clear()
    this.tilePieces.clear()
    for (const { controller } of this.readAhead.values()) controller.abort()
    this.readAhead.clear()
    this.alongside = new WeakMap()
    clearTimeout(this.retryTimer)
    this.tileTokens.clear()
    this.tileFailures.clear()
    this.refetched.clear()
    this.drawnTiles.clear()
    this.tileMode = null
    this.waitingTiles.clear()
    this.tilesFailed = false
    this.routePending = null
    this.reportLaid(new Map())
    for (const id of this.parts.keys()) this.remove(id)
    if (this.route) deleteMesh(gl, this.route.buffers)
    this.shadows.delete(gl)
    gl.deleteProgram(this.program)
    this.map = null
  }
  private remove(id: string) {
    const part = this.parts.get(id)
    if (!part) return
    deleteMesh(this.gl, part.buffers)
    part.shadow.delete(this.gl)
    this.bytes -= part.bytes
    this.parts.delete(id)
    this.partGrid = null
  }
  private sync() {
    if (!this.map || !this.sources.profiles) return
    const { source, layer } = this.sources.profiles
    const b = this.map.getBounds(), c = this.map.getCenter()
    const nw = mercator([b.getWest(), b.getNorth()]), se = mercator([b.getEast(), b.getSouth()]), center = mercator([c.lng, c.lat])
    const reach = 2500 / metresPerUnit(center[1])
    const pad = Math.max(se[0] - nw[0], se[1] - nw[1]) * 0.25
    const clamp = (pad: number): Bounds => ({ minX: Math.max(nw[0] - pad, center[0] - reach), minY: Math.max(nw[1] - pad, center[1] - reach), maxX: Math.min(se[0] + pad, center[0] + reach), maxY: Math.min(se[1] + pad, center[1] + reach) })
    const view = clamp(pad), core = clamp(0)
    const near = new Map<string, number>()
    const inside = new Set<string>()
    const place = (file: string | undefined, bounds: Bounds) => {
      if (!file) return
      near.set(file, Math.min(near.get(file) ?? Infinity, distanceOutside(bounds, center)))
      if (meets(bounds, core)) inside.add(file)
    }
    // The preview's own decks stand in for the served ones they overlap.
    const replaced = (this.preview ?? []).filter(p => meets(p.bounds, view)).map(p => p.bounds)
    const features = queryFeatures(this.map, source, layer).filter(f => {
      const key = `${f.properties?.id}|${f.properties?.mesh ?? f.properties?.line}`
      let bounds = this.bounds.get(key)
      if (!bounds) {
        const points = parseLine(f.properties?.line).map(mercator)
        if (!points.length) return false
        bounds = boundsOf(points, 100)
        if (this.bounds.size >= 2000) this.bounds.clear()
        this.bounds.set(key, bounds)
      }
      if (!meets(bounds, view) || replaced.some(r => meets(bounds, r))) return false
      place(f.properties?.mesh, bounds)
      return true
    })
    const decks = new Map<string, { file: string; zoom: number }>()
    for (const feature of features) {
      const id = String(feature.properties?.id ?? '')
      const file = feature.properties?.mesh
      const zoom = feature._z ?? 0
      if (id && (!decks.has(id) || zoom >= decks.get(id)!.zoom)) decks.set(id, { file: file ?? '', zoom })
    }
    for (const { url, bounds } of this.preview ?? []) if (meets(bounds, view)) {
      const file = url.split('/').at(-1)!
      decks.set(url, { file, zoom: 0 })
      place(file, bounds)
    }
    this.missing = [...decks.values()].some(d => !BRIDGE_MESH_FILE.test(d.file))
    this.settled = !!this.map.getSource(source) && !!this.map.isSourceLoaded?.(source)
    this.lastView = { view, core, center }
    if (this.expectsTiles() && this.tileMode !== false) this.wantTiles(view, core)
    else {
      const files = [...new Set([...decks.values()].flatMap(d => BRIDGE_MESH_FILE.test(d.file) ? [d.file] : []))]
      this.wanted = new Set(files.sort((a, b) => Number(inside.has(b)) - Number(inside.has(a)) || (near.get(a) ?? 0) - (near.get(b) ?? 0)))
      this.inView = new Set(files.filter(file => inside.has(file)))
      this.fetchIndexes(view, center)
      this.planAhead()
    }
    for (const [id, entry] of this.pending) if (!this.wanted.has(id)) { this.pending.delete(id); this.keep(id, entry) }
    for (const [id, request] of this.requests) if (!this.wanted.has(id) && !this.aheadInView.has(id) && !this.ahead.includes(id)) { request.abort(); this.requests.delete(id) }
    for (const id of this.parts.keys()) if (!this.wanted.has(id) && this.bytes > MAX_BYTES) this.remove(id)
    this.updateCover()
    this.pump()
  }
  private updateCover() {
    const covered = deckCover(this.covered, { missing: this.missing, failed: this.tilesFailed || [...this.wanted].some(id => this.failed.has(id)), wanted: this.inView.size + this.waitingTiles.size, resident: [...this.inView].filter(id => this.parts.has(id)).length, settled: this.settled })
    // Objects, routes and shadows rebuild on each change, so a deck set that shifts mid-move waits for moveend.
    if (covered === this.covered && this.map?.isMoving?.()) return
    const flipped = covered !== this.covered
    this.covered = covered
    // Meshes arriving under decks already drawn are taken in together: each rebuild re-stands every object.
    if (flipped) this.rebuild()
    else this.rebuildTimer ??= setTimeout(() => { this.rebuildTimer = undefined; if (!this.map?.isMoving?.()) this.rebuild() }, REBUILD_MS)
  }
  private rebuild() {
    clearTimeout(this.rebuildTimer)
    this.rebuildTimer = undefined
    if (!this.map) return
    const resident = this.covered ? [...this.wanted].filter(id => this.parts.has(id)) : []
    const displayed = this.covered ? `${resident.sort().join(',')}|${this.exaggeration()}|${this.surfaces}` : ''
    if (displayed === this.displayed) return
    this.displayed = displayed
    this.routeDirty = true
    this.syncRoute()
    this.version++
    if (!this.notifyPending) {
      this.notifyPending = true
      queueMicrotask(() => {
        this.notifyPending = false
        if (this.map) this.onBuilt?.()
      })
    }
    this.map.triggerRepaint()
  }

  /** Whether the detail tiles are asked for their deck pieces. */
  private expectsTiles() {
    const template = this.map?.getSource(this.sources.profiles?.source)?.tiles?.[0] as string | undefined
    return !this.preview && !!template && DECK_PIECES_ASKED.test(template)
  }

  /** A detail tile that has loaded: its deck pieces decoded and, where it is in view, drawn on the next frame. */
  private takeTile(tile: any) {
    const id = tile?.tileID?.canonical
    if (!id || id.z < DECK_TILE_ZOOMS.min || !this.expectsTiles() || this.tileMode === false) return
    const alongside = this.release(tile, false)
    // Past the source's maxzoom MapLibre cuts tiles from a deck-zoom one and drops what it does not read: that one is in the HTTP cache.
    if (id.z > DECK_TILE_ZOOMS.max) return void this.readTile(deckTileOf(id))
    // Out of the decks' reach: read if the view comes to want it.
    if (!this.reaches(`${id.z}/${id.x}/${id.y}`)) return
    const raw: ArrayBuffer | undefined = tile.latestRawTileData
    const key = `${id.z}/${id.x}/${id.y}`
    if (!raw) return
    // Read alongside this very load, from the same response: in flight, or done.
    if (alongside && (this.tileTokens.get(key) === alongside.token || this.tilePieces.has(key))) return void this.tilesRead.add(raw)
    if (this.tileTokens.has(key)) return
    if (this.tilesRead.has(raw) && (this.tilePieces.has(key) || this.tileFailures.has(key))) return
    this.tilesRead.add(raw)
    this.readPieces(key, raw)
  }
  /** A tile that lands with its pieces read ahead: they are wanted now, so they draw in its first frame rather than after the next sync. */
  private showTile(tile: any) {
    const id = tile?.tileID?.canonical
    if (!id || id.z < DECK_TILE_ZOOMS.min || !this.lastView || !this.expectsTiles() || !this.tileMode) return
    const key = deckTileOf(id)
    const ids = this.tilePieces.get(key)
    if (!ids?.length || !this.holds(ids) || !meets(tileBounds(key), this.lastView.view)) return
    // A parent whose children already draw stays out, as the sync leaves it.
    if (childrenDrawn(key, child => this.drawnTiles.has(child) && this.holds(this.tilePieces.get(child) ?? []))) return
    const core = meets(tileBounds(key), this.lastView.core)
    for (const piece of ids) {
      this.wanted.add(piece)
      if (core) this.inView.add(piece)
    }
    this.drawnTiles.add(key)
    this.drawOrder = null
    this.pump()
    this.map.triggerRepaint()
  }
  /** Fetch a deck-zoom tile and read its pieces: the read's token, or null where there is nothing to start. */
  private readTile(key: string, signal?: AbortSignal): number | null {
    if (this.tilePieces.has(key) || this.tileTokens.has(key) || this.recentlyFailed(key) || !this.reaches(key)) return null
    const template = this.map.getSource(this.sources.profiles?.source)?.tiles?.[0] as string | undefined
    if (!template) return null
    const [z, x, y] = key.split('/')
    const token = this.begin(key)
    const reload = this.tileFailures.has(key)
    if (reload) this.refetched.add(key)
    fetch(template.replace('{z}', z).replace('{x}', x).replace('{y}', y), { credentials: 'same-origin', cache: reload ? 'reload' : 'default', signal })
      .then(response => (response.ok ? response.arrayBuffer() : Promise.reject(new Error(`Detail tile ${response.status}`))))
      .then(raw => { if (this.tileTokens.get(key) === token) this.readPieces(key, raw, token) })
      .catch(error => {
        if (signal?.aborted) return
        // MapLibre's own copy is the next thing to try, before backing off.
        const tile = this.loadedTile(key)
        if (tile && this.tileTokens.get(key) === token && !this.tileFailures.has(key)) {
          this.tileTokens.delete(key)
          return this.takeTile(tile)
        }
        this.tileFailed(key, token, error)
      })
    return token
  }
  /** MapLibre's loaded copy of a deck-zoom tile, if it has one. */
  private loadedTile(key: string): any {
    const source = this.sources.profiles?.source
    const manager = source && (this.map?.style?.tileManagers?.[source] ?? this.map?.style?.sourceCaches?.[source])
    const [z, x, y] = key.split('/').map(Number)
    for (const id of manager?.getRenderableIds?.() ?? []) {
      const tile = manager.getTileByID(id)
      const c = tile?.tileID?.canonical
      if (c && c.z === z && c.x === x && c.y === y && tile.latestRawTileData) return tile
    }
    return null
  }
  /** Whether a tile meets the view, as far as the decks reach from its centre; true before the first sync. */
  private reaches(key: string) {
    return !this.lastView || meets(tileBounds(key), this.lastView.view)
  }
  private begin(key: string) {
    const token = ++this.tileReads
    this.tileTokens.set(key, token)
    return token
  }
  /** A deck-zoom tile's pieces, from its raw data; the newest read of a tile wins. */
  private readPieces(key: string, raw: ArrayBuffer, token = this.begin(key)) {
    let payload: Uint8Array | null
    try {
      payload = deckField(raw)
    } catch (error) {
      return this.tileFailed(key, token, error)
    }
    if (!payload) {
      // Once tiles are known to carry pieces, one without is a stale answer, not an older barrelman.
      if (this.tileMode) return this.tileFailed(key, token, new Error(`Detail tile ${key} has no deck pieces`))
      this.tileTokens.delete(key)
      return this.withoutPieces()
    }
    this.tileMode = true
    decodeTilePieces(payload).then(({ pieces, failed, geometry }) => {
      if (this.tileTokens.get(key) !== token) return
      if (failed.length) return this.tileFailed(key, token, new Error(`Deck tile ${key}: ${failed.length} decks missing`))
      this.tileTokens.delete(key)
      const ids = this.acceptTile(key, pieces)
      geometry.then(surfaces => this.takeGeometry(key, ids, surfaces), error => this.lostGeometry(key, ids, error))
    }, error => this.tileFailed(key, token, error))
  }
  /** A tile whose pieces could not be had: its decks are unknown, so the flat bridges stay until it is read again. */
  private tileFailed(key: string, token: number, error: unknown) {
    if (this.tileTokens.get(key) !== token) return
    this.tileTokens.delete(key)
    if (!(error instanceof DecoderLost)) {
      this.tileFailures.set(key, { at: performance.now(), count: (this.tileFailures.get(key)?.count ?? 0) + 1 })
      console.warn('[bridges]', error)
      clearTimeout(this.retryTimer)
      this.retryTimer = setTimeout(() => this.map && this.changed(), TILE_RETRY_MS)
    }
    if (this.map) this.changed()
  }
  private recentlyFailed(key: string) {
    const failure = this.tileFailures.get(key)
    return failure !== undefined && performance.now() - failure.at < TILE_RETRY_MS * 2 ** Math.min(failure.count - 1, 5)
  }
  /** Barrelman (or the proxy before it) does not cut decks into tiles: they load per mesh, from the tiles' deck features. */
  private withoutPieces() {
    if (this.tileMode !== null) return
    this.tileMode = false
    this.waitingTiles.clear()
    this.tilesFailed = false
    this.changed()
  }
  private acceptTile(key: string, pieces: DeckPiece[]): string[] {
    if (!this.map) return []
    this.tileFailures.delete(key)
    this.waitingTiles.delete(key)
    for (const old of this.tilePieces.get(key) ?? []) this.drop(old)
    const ids = pieces.map(({ file }) => `${key}|${file}`)
    this.tilePieces.set(key, ids)
    const shown = this.lastView && meets(tileBounds(key), this.lastView.view)
    const core = this.lastView && meets(tileBounds(key), this.lastView.core)
    pieces.forEach(({ mesh }, i) => {
      const entry = { data: mesh, bytes: gpuBytes(mesh) }
      if (!shown) return this.keep(ids[i], entry)
      this.wanted.add(ids[i])
      if (core) this.inView.add(ids[i])
      this.pending.set(ids[i], entry)
    })
    if (shown) {
      this.updateCover()
      this.map.triggerRepaint()
    }
    return ids
  }
  /** A tile whose surfaces could not be read: its decks are dropped and it is read again, as a failed tile is. */
  private lostGeometry(key: string, ids: string[], error: unknown) {
    if (!this.map || this.tilePieces.get(key) !== ids) return
    for (const id of ids) this.drop(id)
    this.tilePieces.delete(key)
    // A fresh read already under way stands in for the retry.
    if (!this.tileTokens.has(key)) this.tileFailed(key, this.begin(key), error)
  }
  /** The surfaces a tile's pieces stand on, read after the pieces themselves: given to them wherever they now are. */
  private takeGeometry(key: string, ids: string[], surfaces: Array<MeshGeometry | null>) {
    if (!this.map || this.tilePieces.get(key) !== ids) return
    let changed = false
    ids.forEach((id, i) => {
      const geometry = surfaces[i]
      if (!geometry) return
      const part = this.parts.get(id)
      if (part) {
        Object.assign(part.data, geometry)
        part.bounds = standBounds(geometry.stands)
        this.partGrid = null
      }
      for (const entry of [this.pending.get(id), this.decoded.get(id)]) if (entry) Object.assign(entry.data, geometry)
      changed ||= this.wanted.has(id)
    })
    if (!changed) return
    this.surfaces++
    this.rebuildTimer ??= setTimeout(() => { this.rebuildTimer = undefined; if (!this.map?.isMoving?.()) this.rebuild() }, REBUILD_MS)
  }
  /** A piece gone from the GPU, the upload queue and the decoded cache. */
  private drop(id: string) {
    this.remove(id)
    this.pending.delete(id)
    const decoded = this.decoded.get(id)
    if (decoded) {
      this.decoded.delete(id)
      this.decodedBytes -= decoded.bytes
    }
  }
  /** Whether each of a tile's pieces is on the GPU, queued, or decoded: one evicted means the tile is read again. */
  private holds(ids: string[]) {
    return ids.every(id => this.parts.has(id) || this.pending.has(id) || this.decoded.has(id))
  }
  /** The pieces of the detail tiles drawn for the view; until a tile in view has its pieces, the decks do not cover. */
  private wantTiles(view: Bounds, core: Bounds) {
    const source = this.sources.profiles!.source
    const manager = this.map.style?.tileManagers?.[source] ?? this.map.style?.sourceCaches?.[source]
    const tiles = new Map<string, any>()
    for (const id of manager?.getRenderableIds?.() ?? []) {
      const tile = manager.getTileByID(id)
      const c = tile?.tileID?.canonical
      if (c && c.z >= DECK_TILE_ZOOMS.min) tiles.set(deckTileOf(c), tile)
    }
    // A tile whose load was not announced (a reload after an error), or one that only now comes within the decks' reach;
    // one that errored lets go of its read, so its reload starts another.
    const along = sharesFetches()
    for (const id of manager?.getIds?.() ?? []) {
      const tile = manager.getTileByID(id)
      if (tile?.state === 'errored') this.release(tile, false)
      else if (along && tile?.state === 'loading') this.readAlongside(tile)
    }
    // While a tile's children load MapLibre draws it beside them, clipped; its pieces cannot be, so both draw until all its children's are held.
    const ready = (key: string) => !!this.tilePieces.get(key) && this.holds(this.tilePieces.get(key)!)
    const held = (key: string) => tiles.has(key) && ready(key)
    const drawn = [...tiles.keys()].filter(key => !childrenDrawn(key, held))
    // MapLibre drops a tile once its replacements have data, before their pieces are decoded: it draws on until they are.
    const heldNow = (key: string) => drawn.includes(key) && ready(key)
    for (const key of this.drawnTiles) if (!drawn.includes(key) && ready(key) && !coveredBy(key, heldNow)) drawn.push(key)
    this.drawnTiles = new Set(drawn)
    const wanted = new Set<string>(), inView = new Set<string>()
    const waiting = new Set<string>()
    let failed = false
    for (const key of drawn) {
      const bounds = tileBounds(key)
      if (!meets(bounds, view)) continue
      let ids = this.tilePieces.get(key)
      if (ids && !this.holds(ids)) {
        for (const id of ids) this.drop(id)
        this.tilePieces.delete(key)
        ids = undefined
      }
      if (!ids) {
        const tile = tiles.get(key)
        // A failed tile is fetched afresh once its retry is due; one evicted is read again from MapLibre's copy.
        if (this.tileFailures.has(key) || this.refetched.has(key)) {
          if (!this.recentlyFailed(key)) this.readTile(key)
        } else {
          if (tile?.latestRawTileData) this.tilesRead.delete(tile.latestRawTileData)
          this.takeTile(tile)
        }
        if (meets(bounds, core)) {
          waiting.add(key)
          failed ||= this.recentlyFailed(key)
        }
        continue
      }
      for (const id of ids) {
        wanted.add(id)
        if (meets(bounds, core)) inView.add(id)
      }
    }
    // Tiles long out of view keep nothing: their pieces are evicted like any part, and they are read again on return.
    for (const [key, ids] of this.tilePieces) if (!this.drawnTiles.has(key) && !this.holds(ids)) {
      for (const id of ids) this.drop(id)
      this.tilePieces.delete(key)
    }
    this.wanted = wanted
    this.inView = inView
    this.waitingTiles = waiting
    this.tilesFailed = failed
  }

  private pump() {
    if (!this.map) return
    if (this.expectsTiles() && this.tileMode !== false) {
      for (const id of this.wanted) {
        const ready = this.decoded.get(id)
        if (!ready || this.parts.has(id) || this.pending.has(id)) continue
        this.decoded.delete(id)
        this.decodedBytes -= ready.bytes
        this.pending.set(id, ready)
        this.map.triggerRepaint()
      }
      return
    }
    const template = this.map.getSource(this.sources.profiles?.source)?.tiles?.[0] as string | undefined
    if (!template || !template.includes('/detail/')) return
    for (const id of this.wanted) {
      const ready = this.decoded.get(id)
      if (!ready || this.parts.has(id) || this.pending.has(id)) continue
      this.decoded.delete(id)
      this.decodedBytes -= ready.bytes
      this.pending.set(id, ready)
      this.map.triggerRepaint()
    }
    const ahead = this.decodedBytes < MAX_DECODED ? this.ahead : []
    for (const id of [...this.wanted, ...ahead]) {
      if (this.requests.size >= MAX_REQUESTS) break
      if (this.parts.has(id) || this.pending.has(id) || this.decoded.has(id) || this.requests.has(id) || this.failed.has(id)) continue
      const controller = new AbortController()
      this.requests.set(id, controller)
      const url = this.preview?.find(p => p.url.endsWith(id))?.url ?? template.replace(/\/detail\/[^?]+/, `/bridges/models/${id}`)
      void this.load(id, url, controller, this.inView.has(id) || this.aheadInView.has(id) ? 'high' : 'low')
    }
  }
  private async load(id: string, url: string, controller: AbortController, priority: RequestPriority) {
    let timedOut = false
    const timer = setTimeout(() => { timedOut = true; controller.abort() }, LOAD_TIMEOUT_MS)
    try {
      const response = await fetch(url, { signal: controller.signal, credentials: 'include', priority })
      if (!response.ok) throw new Error(`Bridge mesh: ${response.status}`)
      const mesh = await decodeMesh(await response.arrayBuffer())
      if (!this.map || controller.signal.aborted) return
      this.accept(id, mesh)
    } catch (error) {
      if (error instanceof DecoderLost) return
      if (timedOut || !controller.signal.aborted) {
        this.failed.add(id)
        this.updateCover()
        console.warn('[bridges]', error)
      }
    } finally {
      clearTimeout(timer)
      if (this.requests.get(id) === controller) this.requests.delete(id)
      this.pump()
    }
  }
  /** Fetches the indexes of the tiles the view meets, and drops those it has left. */
  private fetchIndexes(view: Bounds, [cx, cy]: Point) {
    const template = this.map.getSource(this.sources.profiles?.source)?.tiles?.[0] as string | undefined
    if (this.preview || !template?.includes('/detail/')) return
    const n = 2 ** INDEX_ZOOM
    const tiles = this.map.getZoom() >= INDEX_ZOOM ? indexTiles(view) : []
    const near = new Set(tiles)
    let dropped = false
    for (const [tile, index] of this.indexes) {
      if (near.has(tile)) continue
      if (index instanceof AbortController) index.abort()
      this.indexes.delete(tile)
      dropped = true
    }
    if (dropped) this.indexed = new Map([...this.indexes.values()].flatMap(i => (i instanceof AbortController ? [] : i.map(d => [d.file, d.bounds] as const))))
    const [x, y] = [Math.floor(cx * n), Math.floor(cy * n)]
    for (const tile of tiles) {
      if (this.indexes.has(tile)) continue
      const controller = new AbortController()
      this.indexes.set(tile, controller)
      const [tx, ty] = tile.split('/').map(Number)
      void this.loadIndex(tile, template.replace(/\/detail\/[^?]+/, `/bridges/index/${INDEX_ZOOM}/${tile}`), controller, Math.abs(tx - x) + Math.abs(ty - y) <= 1 ? 'high' : 'low')
    }
  }
  private async loadIndex(tile: string, url: string, controller: AbortController, priority: RequestPriority) {
    try {
      const response = await fetch(url, { signal: controller.signal, credentials: 'include', priority })
      if (!response.ok) throw new Error(`Bridge deck index: ${response.status}`)
      const decks = parseIndex(await response.json())
      if (!this.map || controller.signal.aborted) return
      for (const { file, bounds } of decks) this.indexed.set(file, bounds)
      this.indexes.set(tile, decks)
      this.planAhead()
      this.pump()
    } catch (error) {
      // Without an index the view's meshes still load, once its detail tiles do.
      if (!controller.signal.aborted) {
        this.indexes.set(tile, [])
        if (!this.indexWarned) console.warn('[bridges]', error)
        this.indexWarned = true
      }
    }
  }
  /** The indexed meshes the view will want that are not loaded yet: those in view itself first, then the nearest. */
  private planAhead() {
    if (!this.lastView) return
    const { view, core, center } = this.lastView
    const ahead: Array<[string, number]> = []
    this.aheadInView = new Set()
    for (const [file, bounds] of this.indexed) {
      if (!meets(bounds, view) || this.wanted.has(file) || this.parts.has(file) || this.pending.has(file) || this.decoded.has(file)) continue
      const inView = meets(bounds, core)
      if (inView) this.aheadInView.add(file)
      ahead.push([file, (inView ? 0 : 1) + distanceOutside(bounds, center)])
    }
    this.ahead = ahead.sort((a, b) => a[1] - b[1]).map(([file]) => file)
  }
  /** A decoded mesh: uploaded next frame when its deck is wanted, else kept for when it is. */
  private accept(id: string, data: BakedMesh) {
    this.failed.delete(id)
    if (this.parts.has(id) || this.pending.has(id)) return
    const bytes = gpuBytes(data)
    if (!this.wanted.has(id)) return this.keep(id, { data, bytes })
    for (const old of this.parts.keys()) if (!this.wanted.has(old) && this.bytes + bytes > MAX_BYTES) this.remove(old)
    this.pending.set(id, { data, bytes })
    this.map.triggerRepaint()
  }
  private keep(id: string, entry: { data: BakedMesh; bytes: number }) {
    if (this.decoded.has(id)) return
    this.decoded.set(id, entry)
    this.decodedBytes += entry.bytes
    for (const [old, { bytes }] of this.decoded) {
      if (this.decodedBytes <= MAX_DECODED) break
      this.decoded.delete(old)
      this.decodedBytes -= bytes
    }
  }
  private syncRoute() {
    if (!this.map || !this.routeDirty) return
    if (!this.covered) return this.reportLaid(new Map())
    this.routeDirty = false
    if (this.route) deleteMesh(this.gl, this.route.buffers)
    this.route = null
    this.routePending = null
    const parts = [...this.parts].filter(([id]) => this.wanted.has(id)).map(([, part]) => part)
    const lines = parts.length ? this.routeSources.flatMap(source => {
      const track = this.sources.track?.(source)
      return queryFeatures(this.map, source).flatMap(f => linesOf(f.geometry).map(line => ({ source, points: line.map(mercator), measure: track?.measure, offset: track?.offset, rides: track?.rides })))
    }) : []
    const laid = new Map<string, RouteSpan[]>()
    if (lines.length) {
      const origin = parts[0].data.origin
      const mesh = { ...deckMeshOut(), lift: [] as number[] }
      routeOverlay(mesh, lines, parts.flatMap(p => p.data.stands.map(s => s.surface)), origin).forEach((spans, i) => {
        laid.set(lines[i].source, [...(laid.get(lines[i].source) ?? []), ...spans])
      })
      this.routePending = { mesh, origin }
      this.map.triggerRepaint()
    }
    this.reportLaid(laid)
  }
  /** Tells each tracked route where it is laid over the decks now; nowhere while they do not cover. */
  private reportLaid(laid: Map<string, RouteSpan[]>) {
    for (const source of this.routeSources) this.sources.track?.(source)?.laid?.(laid.get(source) ?? [])
  }
  /** Rebuilds the routes laid over the decks, as when a route's measure changes. */
  refreshRoutes() {
    this.routeDirty = true
    this.syncRoute()
  }
  /** Metres of the measured route already travelled, drawn in the travelled colours. */
  setTravelled(metres: number) {
    if (Math.abs(metres - this.travelled) < 1) return
    this.travelled = metres
    if (this.route) this.map?.triggerRepaint()
  }
  /** The parts whose stands may hold a point. */
  private partsNear([x, y]: Point): Array<[string, Part]> {
    if (!this.partGrid) {
      const cells = new Map<number, Array<[string, Part]>>()
      const anywhere: Array<[string, Part]> = []
      for (const entry of this.parts) {
        const b = entry[1].bounds
        if (!b) { anywhere.push(entry); continue }
        for (let cx = Math.floor(b.minX / PART_CELL); cx <= Math.floor(b.maxX / PART_CELL); cx++)
          for (let cy = Math.floor(b.minY / PART_CELL); cy <= Math.floor(b.maxY / PART_CELL); cy++) {
            const key = cx * PART_ROW + cy
            const list = cells.get(key)
            if (list) list.push(entry)
            else cells.set(key, [entry])
          }
      }
      this.partGrid = { cells, anywhere }
    }
    const near = this.partGrid.cells.get(Math.floor(x / PART_CELL) * PART_ROW + Math.floor(y / PART_CELL)) ?? NONE
    return this.partGrid.anywhere.length ? [...near, ...this.partGrid.anywhere] : near
  }
  surfaceAt(lng: number, lat: number): number | null {
    if (!this.covered) return null
    const point = mercator([lng, lat])
    let best: Stand | null = null
    for (const [id, part] of this.partsNear(point)) {
      if (!this.wanted.has(id) || (part.bounds && !holds(part.bounds, point))) continue
      const hit = standing(part.data.stands, point)
      if (hit && (!best || hit.z > best.z)) best = hit
    }
    return best && this.drawnAt(best)
  }
  /** The decks drawn, each on the surface it stands on; none while they are not. */
  standing(): BakedMesh['stands'] {
    if (!this.covered) return []
    return [...this.parts].flatMap(([id, part]) => (this.wanted.has(id) ? part.data.stands : []))
  }
  /** The ground under the decks drawn, or null while they are not. */
  footprints(): GeoJSON.MultiPolygon | null {
    if (!this.covered) return null
    return deckFootprints([...this.parts].flatMap(([id, part]) => (this.wanted.has(id) ? part.data.stands.map(s => s.chain) : [])))
  }
  standOn(lng: number, lat: number, along?: [number, number]): number | null {
    if (!this.covered) return null
    const point = mercator([lng, lat])
    let best: Stand | null = null
    for (const [id, part] of this.partsNear(point)) {
      if (!this.wanted.has(id) || (part.bounds && !holds(part.bounds, point))) continue
      const hit = standing(part.data.stands, point, along)
      if (!hit) continue
      if (!(along && runsWith(part.data.tracks, point, along, 1)) && hit.height < BOX_MIN && underWay(part.data.under, point, along)) continue
      if (!best || hit.z > best.z) best = hit
    }
    return best && this.drawnAt(best)
  }
  /** Metres up a surface is drawn: its true height over the exaggerated ground. */
  private drawnAt(hit: Stand): number {
    return hit.z + (this.exaggeration() - 1) * hit.lift
  }
  render(gl: WebGL2RenderingContext, args: any) {
    if (!programReady(gl, this.program, 'bridge') || !this.shadows.ready(gl)) { this.map.triggerRepaint(); return }
    if (this.pending.size) {
      const started = performance.now()
      for (const [id, { data, bytes }] of this.pending) {
        // The view's own meshes go up together until the decks cover, and a tile's pieces always do: the frame that draws the tile has them.
        const spent = performance.now() - started
        if (spent > UPLOAD_BUDGET_MS && (!this.inView.has(id) || (this.covered && (!this.tileMode || spent > TILE_UPLOAD_BUDGET_MS)))) continue
        this.pending.delete(id)
        const buffers = uploadMesh(gl, data)
        const shadow = new MeshShadow()
        shadow.set(gl, buffers.position, data.ranges.paintFrom, data.origin, buffers.indices, buffers.lift)
        this.parts.set(id, { data: { origin: data.origin, ranges: data.ranges, stands: data.stands, under: data.under, tracks: data.tracks }, buffers, shadow, bytes, bounds: standBounds(data.stands), extent: extentOf(data.position, data.origin) })
        this.partGrid = null
        this.bytes += bytes
      }
      this.updateCover()
      if (this.pending.size) this.map.triggerRepaint()
    }
    if (this.routePending) {
      const { mesh, origin } = this.routePending
      this.routePending = null
      this.route = { data: { origin, ranges: { paintFrom: 0, railsFrom: 0, routesFrom: 0 }, stands: [], under: [], tracks: [] }, buffers: uploadMesh(gl, mesh), shadow: new MeshShadow(), bytes: 0, bounds: null, extent: null }
    }
    if (!this.drawing || !this.drawn) return
    // A coarser tile's piece has no paint: drawn first, so a finer one's paint over the same deck lands on top.
    if (!this.drawOrder || this.drawOrder.parts !== this.parts.size || this.drawOrder.wanted !== this.wanted) {
      const ids = [...this.parts.keys()].filter(id => this.wanted.has(id))
      if (this.tileMode) ids.sort((a, b) => parseInt(a) - parseInt(b))
      this.drawOrder = { parts: this.parts.size, wanted: this.wanted, ids }
    }
    const projection = args?.defaultProjectionData?.mainMatrix ?? args?.modelViewProjectionMatrix ?? args
    const [from, to] = HD_FADE
    const hd = this.sources.hd?.() === false ? 0 : Math.max(0, Math.min(1, (this.map.getZoom() - from) / (to - from)))
    const terrain = this.map.getTerrain?.()
    const exaggeration = terrain?.exaggeration ?? 1
    const shade = liveBuildingShade()
    const light = styleLight(this.map)
    useMeshProgram(gl, this.program, light.position, {
      relief: { intensity: light.intensity, strength: terrain?.shading ?? 0 },
      hd, tiles: this.map.transform?.worldSize ? { frame: tileZoomFrame(this.map.transform), from } : undefined, palette: this.colors, elevationScale: exaggeration, minLinePx: MIN_LINE_PX, pixelRatio: this.map.getPixelRatio?.() ?? 1,
      // The sun's map is this frame's only: a frame the buildings skip leaves none.
      sun: { frame: this.sun, alpha: shade ? shade.shadowAlpha * shade.groundOpacity() : 0, color: shade?.shadowColor },
      occlusion: { map: this.occlusion, gradeBias: TOUCHDOWN.bias },
    })
    gl.enable(gl.DEPTH_TEST)
    gl.depthFunc(gl.LEQUAL)
    gl.disable(gl.CULL_FACE)
    const view = { projection, eye: eyeOf(projection), hd, exaggeration, rails: this.map.getZoom() >= RAILS_FROM }
    const sight = this.sight()
    for (const id of this.drawOrder.ids) {
      const part = this.parts.get(id)
      if (part && (!part.extent || !sight || meets(part.extent, sight))) this.drawPart(gl, view, part)
    }
    if (this.route && this.covered) this.drawPart(gl, view, this.route, this.travelled)
    gl.bindVertexArray(null)
    this.sun = null
    this.occlusion = null
  }
  /** The ground in view, mercator, with room for what stands on it; null where the map cannot say. */
  private sight(): Bounds | null {
    const bounds = this.map.getBounds?.()
    if (!bounds) return null
    const [sw, ne] = [mercator([bounds.getWest(), bounds.getSouth()]), mercator([bounds.getEast(), bounds.getNorth()])]
    // A deck high over ground out of sight leans into view as the map tilts.
    const pad = (DECK_REACH * Math.tan((Math.min(this.map.getPitch?.() ?? 0, 85) * Math.PI) / 180)) / metresPerUnit(sw[1])
    return { minX: Math.min(sw[0], ne[0]) - pad, minY: Math.min(sw[1], ne[1]) - pad, maxX: Math.max(sw[0], ne[0]) + pad, maxY: Math.max(sw[1], ne[1]) + pad }
  }
  private drawPart(gl: WebGL2RenderingContext, view: { projection: ArrayLike<number>; eye: [number, number, number] | null; hd: number; exaggeration: number; rails: boolean }, part: Part, travelled = -1) {
    const { origin } = part.data
    const relative: [number, number, number] | null = view.eye && [view.eye[0] - origin[0], view.eye[1] - origin[1], view.eye[2]]
    const mesh = bindMesh(gl, this.program, part.buffers, translate(view.projection, [origin[0], origin[1], 0]), {
      origin, travelled, eye: relative, perMetre: (part.buffers.lift ? 1 : view.exaggeration) / metresPerUnit(origin[1]),
    })
    const { paintFrom, railsFrom, routesFrom } = part.data.ranges
    const end = part.buffers.count
    // What lies over the asphalt: paint, then rails from the zoom they show at, then routes. Most pieces have none.
    const paintTo = view.hd > 0 ? railsFrom : paintFrom
    const overFrom = view.rails ? railsFrom : routesFrom
    const draw = (writeDepth: boolean) => {
      mesh.draw(0, paintFrom)
      if (paintTo === paintFrom && overFrom === end) return
      // Paint and routes sit a few centimetres over the asphalt; the offset keeps them in front of it at any distance.
      gl.enable(gl.POLYGON_OFFSET_FILL)
      gl.polygonOffset(-2, -2)
      // Paint is a decal: each mark tested against the deck but not the marks laid before it, so the later one shows where two meet.
      gl.depthMask(false)
      if (!writeDepth && paintTo === overFrom) mesh.draw(paintFrom, end)
      else {
        mesh.draw(paintFrom, paintTo)
        gl.depthMask(writeDepth)
        mesh.draw(overFrom, end)
      }
      gl.disable(gl.POLYGON_OFFSET_FILL)
    }
    const ghost = ghostBlend(gl, this.opacity)
    if (!ghost) {
      gl.disable(gl.BLEND)
      // Colour first, drawn toward the eye where a deck lies on the ground and so
      // over terrain a little too high; then the true depth, which is what anything drawn later meets.
      mesh.bias(true)
      gl.depthMask(false)
      draw(false)
      mesh.bias(false)
    }
    gl.depthMask(!ghost)
    draw(!ghost)
  }
}

/** Metres a deck may stand over the ground. */
const DECK_REACH = 150

/** Where a mesh's vertices lie on the map, from positions about its origin. */
export function extentOf(position: ArrayLike<number>, origin: Point): Bounds {
  let [minX, minY, maxX, maxY] = [Infinity, Infinity, -Infinity, -Infinity]
  for (let i = 0; i < position.length; i += 3) {
    const [x, y] = [position[i], position[i + 1]]
    if (x < minX) minX = x
    if (x > maxX) maxX = x
    if (y < minY) minY = y
    if (y > maxY) maxY = y
  }
  return { minX: origin[0] + minX, minY: origin[1] + minY, maxX: origin[0] + maxX, maxY: origin[1] + maxY }
}

/** The bounds of every surface a mesh's decks stand on, or null where one has none and so cannot be skipped. */
/** Mercator units per cell of the parts' grid, about 300 m; `PART_ROW` cells to a row, more than the world holds. */
const PART_CELL = 2 ** -17
const PART_ROW = 2 ** 18
const NONE: Array<[string, Part]> = []

function standBounds(stands: BakedMesh['stands']): Bounds | null {
  if (!stands.length || stands.some(s => !s.surface.bounds)) return stands.length ? null : { minX: 1, minY: 1, maxX: 0, maxY: 0 }
  const all = stands.map(s => s.surface.bounds!)
  return { minX: Math.min(...all.map(b => b.minX)), minY: Math.min(...all.map(b => b.minY)), maxX: Math.max(...all.map(b => b.maxX)), maxY: Math.max(...all.map(b => b.maxY)) }
}

/** How far a point lies outside bounds, in mercator units: zero inside. */
const distanceOutside = (b: Bounds, [x, y]: Point) => Math.hypot(Math.max(b.minX - x, 0, x - b.maxX), Math.max(b.minY - y, 0, y - b.maxY))

/** Detail tile urls that ask barrelman for deck pieces. */
export const DECK_PIECES_ASKED = /[?&]decks=1(&|$)/
/** A read of a deck-zoom tile started alongside MapLibre's load of it, and how many loading tiles hold it. */
type Alongside = { key: string; token: number; controller: AbortController; users: number }

/** Whether the browser answers two requests for one url at once with one download: true but for WebKit. */
const sharesFetches = () => typeof navigator === 'undefined' || !/AppleWebKit/.test(navigator.userAgent) || /Chrome|Chromium|Edg/.test(navigator.userAgent)

/** The zooms barrelman cuts deck pieces at. */
export const DECK_TILE_ZOOMS = { min: 14, max: 16 } as const

/** The deck-zoom tile, as `z/x/y`, that a detail tile's pieces come from: itself, or its ancestor past the deck zooms. */
function deckTileOf({ z, x, y }: { z: number; x: number; y: number }): string {
  const up = Math.max(0, z - DECK_TILE_ZOOMS.max)
  return `${z - up}/${x >> up}/${y >> up}`
}

/** Whether a `z/x/y` tile's whole area is drawn by tiles `held` says are ready: itself, an ancestor, or all its descendants. */
function coveredBy(key: string, held: (key: string) => boolean): boolean {
  if (held(key)) return true
  let [z, x, y] = key.split('/').map(Number)
  while (z > DECK_TILE_ZOOMS.min) {
    ;[z, x, y] = [z - 1, x >> 1, y >> 1]
    if (held(`${z}/${x}/${y}`)) return true
  }
  return childrenDrawn(key, held)
}

/** Whether all of a `z/x/y` tile's area is covered by descendants that `held` says are ready to draw. */
function childrenDrawn(key: string, held: (key: string) => boolean): boolean {
  const [z, x, y] = key.split('/').map(Number)
  if (z >= DECK_TILE_ZOOMS.max) return false
  return [0, 1].every(i => [0, 1].every(j => {
    const child = `${z + 1}/${2 * x + i}/${2 * y + j}`
    return held(child) || childrenDrawn(child, held)
  }))
}

/** A tile's bounds in mercator units, from `z/x/y`. */
function tileBounds(key: string): Bounds {
  const [z, x, y] = key.split('/').map(Number)
  const n = 2 ** z
  return { minX: x / n, minY: y / n, maxX: (x + 1) / n, maxY: (y + 1) / n }
}
