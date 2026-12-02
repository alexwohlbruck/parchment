/**
 * Fetching, ahead of time, what a later shot will draw, so the camera lands
 * on a finished city instead of one assembling itself.
 *
 * Everything goes into the browser's HTTP cache (every tile and model the map
 * reads is served with a max-age), so the map's own requests for it later are
 * answered from disk. What is fetched is what the map will ask for:
 *
 * - The tiles of every tiled source a visible layer draws from, as MapLibre
 *   itself would choose them for the shot (its pitch, bearing, padding and
 *   the frame's size included, so the pitched view's far side too). A run
 *   of preloads along one descent fills in the whole zooms between them.
 * - The terrain, which the map reads through the `fine-terrain://` protocol:
 *   that cannot be fetched, so the raw tiles behind it are.
 * - The tunnel cuts the street view reads on its own, and the landmark models
 *   named in the landmark tiles.
 * - Layers the host will turn on later (`layers`): for transit, the feed
 *   index, the manifests (into memory: they are `no-cache`) and the tiles.
 *
 * It waits for the map's first idle, so it never competes with the first
 * paint, and asks at low priority, a few at a time, so it never queues ahead
 * of what is on screen. Each URL is fetched once per page.
 */
import { FINE_TERRAIN_TILES, rawTerrainTiles } from '@/lib/map-style/terrain'
import { LANDMARK_TILES, TUNNEL_CUT_TILES } from '@/lib/map-style/detail-layers'
import { buildTileUrl } from '@/lib/map-style/build'
import { layerProperties } from '@/lib/map-tunnels/cut-tile'
import { withElevationFormat } from '@/lib/map-elevation/elevated-lines'
import { ensureRegions, proxyBase } from '@/services/layers/features/portolan/portolan-client'
import { planMounts } from '@/services/layers/features/portolan/portolan-mounts'
import { TRANSIT_GROUP_ID } from '@/services/layers/features/portolan/portolan-ui'
import { prefetchFeedStyles } from '@/services/layers/features/portolan/portolan-transit.service'
import type { EmbedCamera } from './protocol'

// eslint-disable-next-line @typescript-eslint/no-explicit-any
type MapLike = any

type Shot = { center: [number, number]; zoom: number; pitch: number; bearing: number; padding: Required<NonNullable<EmbedCamera['padding']>> }

type Template = { url: string; minzoom: number; maxzoom: number; tileSize: number; bounds?: number[]; raster?: boolean }

const CONCURRENCY = 6
/** Tiles parsed ahead at once: enough to keep the workers busy, few enough that the view's own tiles never wait long behind them. */
const PARSE_CONCURRENCY = 4
/**
 * How many screens of tiles each source keeps once they are off screen
 * (MapLibre's default is 5). Parsed-ahead tiles wait there, and a descent
 * drops a screen or two at every zoom it passes, which would push them out.
 */
const CACHE_ZOOM_LEVELS = 12
/** A ceiling on one page's preloading, whatever it is asked for. */
const BUDGET = 1500
/** Where the tunnel layer reads its cuts, and from what zoom (see tunnel-layer.ts). */
const CUT_ZOOM = 14
const CUT_MIN_ZOOM = 15
const MODEL_RE = /^[a-z0-9]+(-[a-z0-9]+)*\.[0-9a-f]{12}\.glb$/

const lngOf = (x: number) => x * 360 - 180
const latOf = (y: number) => (Math.atan(Math.sinh(Math.PI * (1 - 2 * y))) * 180) / Math.PI

type TileKey = { z: number; x: number; y: number }

/**
 * The tiles MapLibre would load for one source at a shot, asked of MapLibre
 * itself: `coveringTiles` reads the camera through `this._camera`, so it is
 * called with a stand-in holding the shot's camera, projected in the map's
 * own context. The real camera is not touched, and nothing is drawn.
 *
 * Those are this fork's internals; where they are missing, a square of tiles
 * around the centre stands in.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
type TileID = any

/** MapLibre's own tile IDs for a source at a shot, or null where the internals are not there. */
function coverIds(map: MapLike, shot: Shot, opts: { tileSize: number; minzoom?: number; maxzoom?: number; roundZoom?: boolean }): TileID[] | null {
  const cam = map._camera
  if (!cam?._projectState || !cam._viewAsDrawn) return null
  try {
    const state = {
      ...cam._viewAsDrawn(),
      center: { lng: shot.center[0], lat: shot.center[1] },
      zoom: shot.zoom,
      pitchInRadians: (shot.pitch * Math.PI) / 180,
      bearingInRadians: (shot.bearing * Math.PI) / 180,
      padding: shot.padding,
      elevation: 0,
    }
    const stand = { _camera: { projectedCamera: cam._projectState(state), context: cam.context } }
    return map.coveringTiles.call(stand, opts)
  } catch {
    return null
  }
}

function covering(map: MapLike, shot: Shot, t: Template): TileKey[] {
  const ids = coverIds(map, shot, { tileSize: t.tileSize, minzoom: t.minzoom, maxzoom: t.maxzoom, roundZoom: t.raster })
  if (ids) return ids.map(id => id.canonical as TileKey)
  const z = Math.max(t.minzoom, Math.min(t.maxzoom, Math.floor(shot.zoom + Math.log2(512 / t.tileSize))))
  const n = 2 ** z
  const cx = Math.floor(((shot.center[0] + 180) / 360) * n)
  const r = (shot.center[1] * Math.PI) / 180
  const cy = Math.floor(((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2) * n)
  const out: TileKey[] = []
  for (let dx = -2; dx <= 2; dx++) for (let dy = -2; dy <= 2; dy++) out.push({ z, x: cx + dx, y: cy + dy })
  return out
}

/** Whether a tile overlaps `[w, s, e, n]`. */
function inBounds({ z, x, y }: TileKey, b?: number[]) {
  if (b?.length !== 4) return true
  const n = 2 ** z
  return !(lngOf((x + 1) / n) < b[0] || lngOf(x / n) > b[2] || latOf(y / n) < b[1] || latOf((y + 1) / n) > b[3])
}

const fill = (url: string, { z, x, y }: TileKey) => {
  const n = 2 ** z
  return url.replace('{z}', String(z)).replace('{x}', String(((x % n) + n) % n)).replace('{y}', String(y))
}

/** Tiled sources the style draws from at this zoom, as fetchable templates. */
/** Sources a visible layer draws from at zoom `Z`: what the map will load there. */
function sourcesAt(style: MapLike, Z: number): Set<string> {
  const used = new Set<string>()
  for (const layer of style?.layers ?? []) {
    if (!layer.source || layer.layout?.visibility === 'none') continue
    if ((layer.minzoom ?? 0) > Z || (layer.maxzoom ?? 24) <= Z - 1) continue
    used.add(layer.source)
  }
  return used
}

function styleTemplates(map: MapLike, Z: number): Template[] {
  const style = map.getStyle?.()
  if (!style) return []
  const used = sourcesAt(style, Z)
  const terrain = map.getTerrain?.()?.source
  if (terrain) used.add(terrain)
  const out: Template[] = []
  for (const id of used) {
    const spec = style.sources?.[id]
    if (!spec || !['vector', 'raster', 'raster-dem'].includes(spec.type)) continue
    const tiles: string[] = map.getSource(id)?.tiles ?? spec.tiles ?? []
    for (const template of tiles.slice(0, 1)) {
      let url = template
      let maxzoom = spec.maxzoom ?? 22
      if (url === FINE_TERRAIN_TILES) ({ tiles: url, maxzoom } = rawTerrainTiles(url, maxzoom))
      if (!/^https?:/.test(url) || !url.includes('{z}')) continue
      out.push({ url, maxzoom, minzoom: spec.minzoom ?? 0, tileSize: spec.tileSize ?? (spec.type === 'vector' ? 512 : 256), bounds: spec.bounds, raster: spec.type !== 'vector' })
    }
  }
  return out
}

/** Barrelman's base URL, read off the landmark source the style already has. */
function barrelmanBase(templates: Template[]): string | null {
  const t = templates.find(t => t.url.includes(`/${LANDMARK_TILES}/{z}`))
  return t ? t.url.split(`/${LANDMARK_TILES}/{z}`)[0] : null
}

/**
 * Parse a shot's tiles ahead of time, into each source's own tile cache.
 *
 * The HTTP cache only saves the trip; a tile still has to be parsed and laid
 * out in a worker before it can be drawn, and that, not the network, is most
 * of the time a city takes to appear (150-200 ms a tile, median, against
 * ~30 ms for the fetch). So each visible source loads the tiles MapLibre
 * would pick for the shot, as it would load them, and they are parked where
 * it parks the tiles a view has just left: its out-of-view cache, which
 * `_addTile` looks in before loading anything. Arriving, the map finds them
 * ready.
 *
 * Terrain is left out: a DEM tile's edges are filled in from the tiles
 * around it as it loads in view, which a parked tile would miss. Its data is
 * in the HTTP cache all the same.
 *
 * MapLibre internals, from this fork; anything missing and the step is skipped.
 */
async function parseAhead(map: MapLike, shot: Shot) {
  const managers = Object.entries(map.style?.tileManagers ?? {}) as [string, MapLike][]
  // Any tile on the map gives the class to make more with.
  let Tile: (new (id: TileID, size: number) => MapLike) | null = null
  for (const [, tm] of managers) {
    const t = tm._inViewTiles?.getAllTiles?.()[0]
    if (t) { Tile = t.constructor; break }
  }
  if (!Tile) return
  map._maxTileCacheZoomLevels = Math.max(map._maxTileCacheZoomLevels ?? 0, CACHE_ZOOM_LEVELS)
  const used = sourcesAt(map.getStyle?.(), shot.zoom)
  const jobs: (() => Promise<void>)[] = []
  for (const [id, tm] of managers) {
    const source = tm.getSource?.()
    if (!source || !used.has(id) || !['vector', 'raster'].includes(source.type)) continue
    if (!tm._sourceLoaded || !tm._outOfViewCache || !tm._cachedLayout) continue
    tm._maxTileCacheZoomLevels = Math.max(tm._maxTileCacheZoomLevels ?? 0, CACHE_ZOOM_LEVELS)
    const ids = coverIds(map, shot, { tileSize: source.tileSize, minzoom: source.minzoom, maxzoom: source.maxzoom, roundZoom: source.roundZoom }) ?? []
    for (const id of ids) {
      jobs.push(async () => {
        if (tm.getTileByID(id.key) || tm._outOfViewCache.has(id)) return
        const tile = new Tile!(id, source.tileSize * id.overscaleFactor())
        const generation = tm._layoutGeneration
        try {
          await source.loadTile(tile)
        } catch {
          return
        }
        // Drawn by now, or the source changed under it: either way, not wanted.
        if (!tile.hasData?.() || tile.aborted || tm.getTileByID(id.key) || tm._outOfViewCache.has(id) || generation !== tm._layoutGeneration) {
          tm._unloadTile?.(tile)
          return
        }
        tile.timeAdded = performance.now()
        tile.featureStateRevision = -1
        tm._cachedLayout.set(tile, generation)
        tm._outOfViewCache.add(id, tile, tile.getExpiryTimeout?.())
      })
    }
  }
  const worker = async () => {
    for (let job = jobs.shift(); job; job = jobs.shift()) await job()
  }
  await Promise.all(Array.from({ length: PARSE_CONCURRENCY }, worker))
}

export function createPreloader(getMap: () => MapLike) {
  const seen = new Set<string>()
  const queue: { url: string; then?: (body: ArrayBuffer) => void }[] = []
  const shots: { shot: Shot; layers: string[]; parse: boolean }[] = []
  let last: Shot | null = null
  let started: Promise<void> | null = null
  let running = 0

  function enqueue(url: string, then?: (body: ArrayBuffer) => void) {
    if (seen.has(url) || seen.size >= BUDGET) return
    seen.add(url)
    queue.push({ url, then })
    pump()
  }

  function pump() {
    while (running < CONCURRENCY && queue.length) {
      const job = queue.shift()!
      running++
      fetch(job.url, { mode: 'cors', credentials: 'same-origin', priority: 'low' } as RequestInit)
        // Read to the end: a body left unread can be dropped before it is cached.
        .then(res => (res.ok ? res.arrayBuffer() : null))
        .then(body => { if (body && job.then) job.then(body) })
        .catch(() => undefined)
        .finally(() => { running--; pump() })
    }
  }

  /** After the map's first idle, and the browser's next idle moment. */
  function whenSettled(map: MapLike): Promise<void> {
    return new Promise<void>(resolve => {
      const go = () => ('requestIdleCallback' in window ? requestIdleCallback(() => resolve(), { timeout: 1000 }) : setTimeout(resolve, 200))
      if (map.loaded?.() && map.areTilesLoaded?.()) go()
      else map.once('idle', go)
    })
  }

  async function plan(shot: Shot, layers: string[]) {
    const map = getMap()
    if (!map) return
    const templates = styleTemplates(map, shot.zoom)

    // What the shot covers, at its own zoom: for choosing transit feeds and
    // the tunnel cuts. From the basemap's tiles, which every shot draws.
    const ground = covering(map, shot, { url: '', minzoom: 0, maxzoom: 24, tileSize: 512 })
    if (!ground.length) return
    const box = { w: 180, e: -180, s: 90, n: -90 }
    for (const { z, x, y } of ground) {
      const n = 2 ** z
      box.w = Math.min(box.w, lngOf(x / n)); box.e = Math.max(box.e, lngOf((x + 1) / n))
      box.n = Math.max(box.n, latOf(y / n)); box.s = Math.min(box.s, latOf((y + 1) / n))
    }

    // Transit, when the host will turn it on: the feeds the renderer would
    // mount for this view, chosen as it chooses them.
    if (layers.includes(TRANSIT_GROUP_ID)) {
      const regions = await ensureRegions()
      const { want } = planMounts(regions, box, new Set())
      void prefetchFeedStyles(want.map(r => r.feed))
      for (const r of want) {
        templates.push({
          url: withElevationFormat(`${proxyBase()}/${encodeURIComponent(r.feed)}/{z}/{x}/{y}.mvt`),
          minzoom: 0,
          maxzoom: r.maxzoom ?? 15,
          tileSize: 512,
          bounds: r.bounds,
        })
      }
    }

    const base = barrelmanBase(templates)
    for (const t of templates) {
      const landmarks = base && t.url.includes(`/${LANDMARK_TILES}/{z}`)
      for (const tile of covering(map, shot, t)) {
        if (!inBounds(tile, t.bounds)) continue
        enqueue(fill(t.url, tile), landmarks ? body => {
          // The models the landmark layer will load at this zoom.
          for (const p of layerProperties(body, LANDMARK_TILES)) {
            if (Number(p.minzoom ?? 14) > shot.zoom) continue
            const files = [p.model]
            if (Number(p.detailzoom) <= shot.zoom) files.push(p.detail)
            for (const f of files) if (typeof f === 'string' && MODEL_RE.test(f)) enqueue(`${base}/${LANDMARK_TILES}/models/${f}`)
          }
        } : undefined)
      }
    }

    // The tunnel cuts, which the tunnel layer reads itself at street zoom.
    if (base && shot.zoom >= CUT_MIN_ZOOM) {
      const url = buildTileUrl(base, TUNNEL_CUT_TILES)
      const n = 2 ** CUT_ZOOM
      const tx = (lng: number) => ((lng + 180) / 360) * n
      const ty = (lat: number) => { const r = (lat * Math.PI) / 180; return ((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2) * n }
      const pad = 0.15
      for (let x = Math.floor(tx(box.w) - pad); x <= Math.floor(tx(box.e) + pad); x++) {
        for (let y = Math.floor(ty(box.n) - pad); y <= Math.floor(ty(box.s) + pad); y++) enqueue(fill(url, { z: CUT_ZOOM, x, y }))
      }
    }
  }

  /** Until the fetches queued so far have all come back. */
  function idle() {
    return new Promise<void>(resolve => {
      const check = () => (running || queue.length ? setTimeout(check, 100) : resolve())
      check()
    })
  }

  let draining = false
  async function drain() {
    if (draining) return
    draining = true
    try {
      const parse: Shot[] = []
      for (let next = shots.shift(); next; next = shots.shift()) {
        await plan(next.shot, next.layers)
        if (next.parse) parse.push(next.shot)
      }
      // The fetches first, so parsing reads them from cache; the destination
      // last, so it is the newest in the tile cache and the last to go.
      await idle()
      const map = getMap()
      for (const shot of parse) if (map) await parseAhead(map, shot)
    } finally {
      draining = false
    }
  }

  /**
   * Preload a shot. Successive shots over one place are taken as a descent:
   * the whole zooms between them are filled in, so the tiles the camera
   * passes through on the way are there too.
   */
  function add(camera: EmbedCamera, layers: string[] = []) {
    const map = getMap()
    if (!map || !camera.center) return
    const shot: Shot = {
      center: camera.center,
      zoom: camera.zoom ?? 16,
      pitch: camera.pitch ?? 0,
      bearing: camera.bearing ?? 0,
      padding: { top: 0, bottom: 0, left: 0, right: 0, ...camera.padding },
    }
    const prev = last
    last = shot
    if (prev && Math.abs(prev.center[0] - shot.center[0]) < 0.5 && Math.abs(prev.center[1] - shot.center[1]) < 0.5) {
      for (let z = Math.floor(prev.zoom) + 1; z < shot.zoom; z++) {
        if (z <= prev.zoom) continue
        const k = (z - prev.zoom) / (shot.zoom - prev.zoom)
        shots.push({
          shot: { ...shot, zoom: z, pitch: prev.pitch + (shot.pitch - prev.pitch) * k, bearing: prev.bearing + (shot.bearing - prev.bearing) * k },
          layers,
          parse: false,
        })
      }
    }
    shots.push({ shot, layers, parse: true })
    started ??= whenSettled(map)
    void started.then(drain)
  }

  return { add }
}
