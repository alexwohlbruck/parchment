<script setup lang="ts">
/**
 * The embed's one view: the map, full-bleed, and a message bridge.
 *
 * The map is the app's own — `useMapService().initializeMap`, the same
 * MaplibreStrategy, style builder, landmarks, decks and terrain — with the
 * stores it reads set up for an anonymous visitor before it starts:
 *
 * - Integrations are marked loaded and empty. The map waits on them (they
 *   are how it learns about a Mapbox key), and nothing here needs one.
 * - The layer library is a new user's: the server's default templates, with
 *   no user state on top. The app fetches them, signed in; the embed takes
 *   them from the same source file, so the two cannot disagree.
 * - The category palette is fetched (it is public), as the app does after
 *   sign-in, so POIs wear the app's colours rather than the fallback's.
 * - The accent colour is applied as App.vue applies it.
 * - Settings, camera and theme come from the URL, then from the host.
 *
 * Anything else App.vue does is about the signed-in user — sync, realtime,
 * dialogs, onboarding — and none of it is drawn on the map.
 *
 * Storage is already in memory by the time any of this runs; see
 * `memory-storage.ts`.
 */
import { nextTick, onBeforeUnmount, onMounted, useTemplateRef } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { useThemeStore } from '@/stores/theme.store'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import WaypointMarker from '@/components/map/markers/WaypointMarker.vue'
import type { TripsResponse } from '@/types/directions.types'
import type { Place } from '@/types/place.types'
import { useSearchStore } from '@/stores/search.store'
import { api } from '@/lib/api'
import { mapEventBus } from '@/lib/event-bus'
import { onMapTimeChange, setMapTime } from '@/services/map/map-time.service'
import { DAYNIGHT_LAYER_ID } from '@/lib/map-daynight/daynight'
import { globeSkyOptions } from '@/lib/map-globe/globe-sky'
import { MapEngine, MapProjection } from '@/types/map.types'
import {
  EMBED_CHANNEL,
  EMBED_ORIGINS,
  type EmbedCommand,
  type EmbedEvent,
  type EmbedOverlay,
  type EmbedRect,
  type EmbedTripFrame,
} from './protocol'
import { createPreloader } from './preload'

const container = useTemplateRef<HTMLDivElement>('container')
const mapService = useMapService()
const mapStore = useMapStore()
const themeStore = useThemeStore()
const integrationsStore = useIntegrationsStore()
const layersStore = useLayersStore()
const paletteStore = useCategoryPaletteStore()

const params = new URLSearchParams(location.search)
const num = (key: string, fallback: number) => {
  const v = Number(params.get(key))
  return params.has(key) && Number.isFinite(v) ? v : fallback
}
const flag = (key: string, fallback: boolean) =>
  params.has(key) ? params.get(key) !== '0' && params.get(key) !== 'false' : fallback

const interactive = flag('interactive', false)

/**
 * Where replies go. The referrer's origin is the page that framed us; if it
 * is not one we answer to, we answer nobody, and commands from elsewhere are
 * dropped below.
 */
const hostOrigin = (() => {
  try {
    const origin = new URL(document.referrer).origin
    return EMBED_ORIGINS.includes(origin) ? origin : null
  } catch {
    return null
  }
})()

function send(event: EmbedEvent) {
  if (!hostOrigin || window.parent === window) return
  window.parent.postMessage({ ...event, channel: EMBED_CHANNEL }, hostOrigin)
}

// ---- Anonymous setup, before the map exists --------------------------------

integrationsStore.integrationConfigurations = []
integrationsStore.availableIntegrations = []

themeStore.isDark = params.get('theme') === 'dark'
themeStore.initAccentColor()
void paletteStore.loadPalette()


/**
 * A new user's layer library, from the server's own template list. Imported
 * lazily: it brings the server's schema types with it, which the map does
 * not need to start drawing.
 */
const libraryReady = import('@server/constants/default-layers').then(
  ({ DEFAULT_LAYER_TEMPLATES, DEFAULT_GROUP_TEMPLATES, resolveProxyUrls }) => {
    layersStore.defaultLayerTemplates = DEFAULT_LAYER_TEMPLATES.map((t) => ({
      ...t,
      configuration: resolveProxyUrls(t.configuration, api.defaults.baseURL ?? ''),
    }))
    layersStore.defaultGroupTemplates = DEFAULT_GROUP_TEMPLATES
    layersStore.defaultState = []
  },
)

/**
 * Show or hide layers by template id, as the app's layer picker does. A group
 * takes its whole subtree with it — nested groups and every layer in them —
 * because each layer template ships with `visible: false`: a visible group of
 * invisible layers draws nothing (which is why the cycling and day/night
 * layers were not appearing).
 */
function setLayers(show: string[] = [], hide: string[] = []) {
  return libraryReady.then(() => {
    type Group = { templateId: string; parentGroupId?: string | null }
    type Layer = { templateId: string; groupId?: string | null }
    const groups = layersStore.defaultGroupTemplates as Group[]
    const layers = layersStore.defaultLayerTemplates as Layer[]
    const groupIds = new Set(groups.map((g) => g.templateId))
    const subtree = (root: string) => {
      const ids = new Set([root])
      let grew = true
      while (grew) {
        grew = false
        for (const g of groups) {
          if (g.parentGroupId && ids.has(g.parentGroupId) && !ids.has(g.templateId)) {
            ids.add(g.templateId)
            grew = true
          }
        }
      }
      return ids
    }
    for (const [ids, visible] of [[show, true], [hide, false]] as const) {
      for (const id of ids) {
        if (!groupIds.has(id)) {
          layersStore.updateLayerVisibility(id, visible)
          continue
        }
        const tree = subtree(id)
        for (const g of tree) layersStore.toggleLayerGroupVisibility(g, visible)
        for (const l of layers) if (l.groupId && tree.has(l.groupId)) layersStore.updateLayerVisibility(l.templateId, visible)
      }
    }
  })
}
/** The URL's layers, switched on in the store (the map draws them from there). */
const urlLayers = setLayers((params.get('layers') ?? '').split(',').filter(Boolean))

mapStore.setOwnSettings({
  engine: MapEngine.MAPLIBRE,
  projection: params.get('projection') === 'mercator' ? MapProjection.MERCATOR : MapProjection.GLOBE,
  terrain3d: flag('terrain', true),
  objects3d: flag('objects', true),
  buildings3d: flag('buildings', true),
  // The app's own label settings, for hosts that want a quieter picture
  // (`pois=0` for a skyline without shop badges).
  poiLabels: flag('pois', true),
  transitLabels: flag('pois', true),
})

// `clouds=1`: cloud cover on the globe, as the satellite basemap has it —
// `clouds=static` for the bundled cover, the same every time, rather than live.
const wantsClouds = params.get('clouds') === 'static' || flag('clouds', false)
globeSkyOptions.clouds = wantsClouds && params.get('theme') === 'dark'
globeSkyOptions.staticClouds = params.get('clouds') === 'static'

/**
 * `time` (ISO 8601) pins the sun, moon, stars and night lights to one
 * instant, so a host can show the same sky every visit — and match the
 * still it shows while the map loads. The app's own time controls follow
 * the clock and say so; here the host's time wins.
 */
const pinned = params.get('time') ? new Date(params.get('time')!) : null
if (pinned && !Number.isNaN(pinned.getTime())) {
  setMapTime(pinned)
  onMapTimeChange((t) => {
    if (t?.getTime() !== pinned.getTime()) queueMicrotask(() => setMapTime(pinned))
  })
}

mapStore.setMapCamera({
  center: [num('lng', -40), num('lat', 30)],
  zoom: num('zoom', 1.5),
  pitch: num('pitch', 0),
  bearing: num('bearing', 0),
})

// ---- The raw map, for what the service does not wrap -----------------------

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const raw = (): any => mapStore.getMapStrategy()?.mapInstance

/**
 * Overlays the host has drawn, kept so they can be put back: a theme change
 * rebuilds the style, and a rebuilt style has no memory of sources it was
 * not built with.
 */
const overlays = new Map<string, EmbedOverlay>()

function drawOverlay(o: EmbedOverlay) {
  const map = raw()
  if (!map?.isStyleLoaded?.()) return
  removeOverlay(o.id, false)
  const source = `embed-overlay:${o.id}`
  map.addSource(source, { type: 'geojson', data: o.data })
  o.layers.forEach((layer, i) => {
    map.addLayer({
      source,
      ...layer,
      id: `${source}:${(layer as { id?: string }).id ?? i}`,
    })
  })
}

function removeOverlay(id: string, forget = true) {
  const map = raw()
  const source = `embed-overlay:${id}`
  if (map?.getStyle?.()) {
    for (const layer of map.getStyle().layers ?? []) {
      if (layer.id.startsWith(`${source}:`)) map.removeLayer(layer.id)
    }
    if (map.getSource(source)) map.removeSource(source)
  }
  if (forget) overlays.delete(id)
}

function camera() {
  const map = raw()
  const c = map.getCenter()
  return {
    center: [c.lng, c.lat] as [number, number],
    zoom: map.getZoom(),
    pitch: map.getPitch(),
    bearing: map.getBearing(),
  }
}

// ---- Preloading --------------------------------------------------------------

/** What a later shot will draw, fetched ahead of time: see `preload.ts`. */
const preloader = createPreloader(raw)

// ---- Tracking: the camera steered frame by frame -----------------------------

/**
 * A host scrubbing the camera with scroll, or drifting it, sends a jump every
 * frame. Each jump is a whole move to MapLibre — `movestart`, `move`,
 * `moveend` — and the app treats `moveend` as "the reader has stopped here":
 * it re-gathers the 3D objects for the new zoom, recasts the sun's shadows,
 * re-checks the indoor maps, and so on. Sixty times a second, at a city's
 * zoom, that is more work than there is time for, and the frame locks up.
 *
 * So while jumps keep coming, the map's end-of-move events are held back:
 * one is let through about once a second, so what the view needs still
 * arrives (as it would during one long pan by hand), and a last one when the
 * jumps stop. `move` still fires every frame: it is what keeps the camera's
 * overlays in step, and it is cheap.
 */
const END_EVENTS = new Set(['moveend', 'zoomend', 'pitchend', 'rotateend'])
const TRACK_SETTLE_MS = 250
const TRACK_END_EVERY_MS = 1000
let tracking = false
let lastEnd = 0
let settleTimer: ReturnType<typeof setTimeout> | undefined
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const wrapped = new WeakSet<any>()

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function holdEndEvents(map: any) {
  if (wrapped.has(map)) return
  wrapped.add(map)
  const fire = map.fire.bind(map)
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  map.fire = (event: any, props?: any) => {
    const type = typeof event === 'string' ? event : event?.type
    if (tracking && END_EVENTS.has(type) && performance.now() - lastEnd < TRACK_END_EVERY_MS) return map
    if (type === 'moveend') lastEnd = performance.now()
    return fire(event, props)
  }
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function track(map: any, target: Record<string, unknown>) {
  holdEndEvents(map)
  tracking = true
  map.jumpTo(target)
  clearTimeout(settleTimer)
  settleTimer = setTimeout(() => {
    tracking = false
    // The move the held events belonged to has ended: say so, once.
    map.fire('moveend')
  }, TRACK_SETTLE_MS)
}

// ---- Trips: a plan drawn as the app draws it ---------------------------------

/**
 * A plan a component made, drawn by the app's own machinery: the map
 * strategy's trip layers (TripGroup) draw whichever trips are shown exactly
 * as the app's directions do — each segment in its mode's or line's colour
 * and cased — with the app's own origin and destination pins at
 * the ends. The embed has no waypoint inputs (setting them would have the
 * directions service plan the trip again), so the pins are placed here, with
 * the marker the app uses for them.
 */
let plan: TripsResponse | null = null
let shownTrips: string[] = []
let shownFrame: EmbedTripFrame = 'trips'
/** The pitch trips are framed at, when the host names one. */
let tripPitch: number | undefined
let reframeTimer: ReturnType<typeof setTimeout> | undefined
/** Where the host's panel covers the frame, in the frame's pixels. */
let obstruction: EmbedRect | null = null
/** Or the part it leaves open, when the host says so outright. */
let freeRect: EmbedRect | null = null
const PIN_IDS = ['embed-waypoint-origin', 'embed-waypoint-destination']

/** Dates come over the wire as strings; the app's trip code wants Dates. */
function revive(raw: TripsResponse): TripsResponse {
  const date = (v: unknown) => (typeof v === 'string' ? new Date(v) : v)
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const p = raw as any
  for (const trip of p.trips ?? []) {
    trip.startTime = date(trip.startTime)
    trip.endTime = date(trip.endTime)
    for (const seg of trip.segments ?? []) {
      seg.startTime = date(seg.startTime)
      seg.endTime = date(seg.endTime)
    }
  }
  if (p.request) p.request.departureTime = date(p.request.departureTime)
  p.earliestStart = date(p.earliestStart)
  p.latestEnd = date(p.latestEnd)
  return p
}

function placePins(trips: TripsResponse) {
  const strategy = mapStore.getMapStrategy()
  if (!strategy) return
  const ends = trips.request?.waypoints ?? []
  PIN_IDS.forEach((id, i) => {
    strategy.removeMarker(id)
    const wp = ends[i === 0 ? 0 : ends.length - 1]
    if (!wp) return
    strategy.addVueMarker(
      id,
      { lng: wp.coordinate.lng, lat: wp.coordinate.lat },
      WaypointMarker,
      { type: i === 0 ? 'origin' : 'destination', label: wp.name ?? '' },
      3,
    )
  })
}

/**
 * The part of the frame not covered by the host's panel — the largest strip
 * it leaves, as the app's visible map area is — less a little breathing room,
 * and which way it runs: a band across the top or bottom (`wide`), or a strip
 * down one side.
 */
function freeArea(given?: EmbedRect | null) {
  const map = raw()
  const w = map.getContainer().clientWidth as number
  const h = map.getContainer().clientHeight as number
  const r = given === undefined ? obstruction : null
  let free = { x: 0, y: 0, width: w, height: h }
  const named = given === undefined ? freeRect : given
  if (named) free = named
  else if (r) {
    free = [
      { x: 0, y: 0, width: Math.max(0, r.x), height: h },
      { x: r.x + r.width, y: 0, width: Math.max(0, w - (r.x + r.width)), height: h },
      { x: 0, y: 0, width: w, height: Math.max(0, r.y) },
      { x: 0, y: r.y + r.height, width: w, height: Math.max(0, h - (r.y + r.height)) },
    ].sort((a, b) => b.width * b.height - a.width * a.height)[0]!
    // A panel covering nearly everything leaves nothing to frame in: use it all.
    if (free.width * free.height < w * h * 0.08) free = { x: 0, y: 0, width: w, height: h }
  }
  const mx = Math.min(48, free.width * 0.1) + 8
  const my = Math.min(32, free.height * 0.12) + 6
  return {
    w,
    h,
    box: { x: free.x + mx, y: free.y + my, width: Math.max(24, free.width - 2 * mx), height: Math.max(24, free.height - 2 * my) },
    wide: free.width >= free.height,
  }
}

/** Compass bearing from `a` to `b`, in degrees. */
function bearingBetween(a: { lng: number; lat: number }, b: { lng: number; lat: number }) {
  const k = Math.cos((((a.lat + b.lat) / 2) * Math.PI) / 180)
  return (Math.atan2((b.lng - a.lng) * k, b.lat - a.lat) * 180) / Math.PI
}

/** The points to frame: the shown trips whole, or the way to the first stop and a little of the ride. */
function framePoints(ids: string[], frame: EmbedTripFrame, from: TripsResponse | null = plan): { lng: number; lat: number }[] {
  const trips = (from?.trips ?? []).filter(t => ids.includes(t.id))
  const pts: { lng: number; lat: number }[] = []
  for (const trip of trips) {
    for (const seg of trip.segments) {
      const line = (seg.geometry ?? []) as { lng: number; lat: number }[]
      if (frame === 'first-leg' && seg.mode === 'transit') {
        // The platform and the first stretch of the line out of it.
        pts.push(...line.slice(0, Math.max(2, Math.ceil(line.length * 0.25))))
        return pts
      }
      pts.push(...line)
    }
  }
  return pts
}

/**
 * Frames the shown trips in the uncovered part of the frame, turned so that
 * they run along it — across a band, down a strip. `onlyIfOut` leaves a view
 * that already holds them.
 *
 * Worked out here rather than with `fitBounds` and padding: the app manages
 * the map's padding itself (it would put its own back, moving the view), and
 * a fit ignores pitch, which matters when the free part is a band along the
 * far edge of a pitched view. So: a pinhole camera, as MapLibre's.
 */
function frameTrips(ids: string[], frame: EmbedTripFrame, jump: boolean, onlyIfOut: boolean, duration = 1400) {
  frameAround(framePoints(ids, frame), jump, onlyIfOut, true, duration)
}

/**
 * Frames `pts` in the uncovered part of the frame; `turn` turns the map so
 * that the first point to the last runs along it, else it is north up.
 */
function frameAround(
  pts: { lng: number; lat: number }[],
  jump: boolean,
  onlyIfOut: boolean,
  turn: boolean,
  duration = 1400,
  /** Work out the camera without moving to it, for that open part of the frame. */
  dry?: { free: EmbedRect | null; pitch?: number },
) {
  const map = raw()
  if (!map || pts.length < 2) return null
  const { w, h, box, wide } = freeArea(dry ? dry.free : undefined)
  if (onlyIfOut && !dry) {
    const slack = 16
    const inside = pts.every(p => {
      const { x, y } = map.project([p.lng, p.lat])
      return x >= box.x - slack && x <= box.x + box.width + slack && y >= box.y - slack && y <= box.y + box.height + slack
    })
    if (inside) return null
  }
  // Start to end runs left to right across a band, or top to bottom down a
  // strip, whichever way keeps the map closer to north up.
  const travel = bearingBetween(pts[0]!, pts[pts.length - 1]!)
  let bearing = !turn ? 0 : wide ? travel - 90 : travel - 180
  bearing = ((((bearing + 180) % 360) + 360) % 360) - 180
  if (bearing > 90) bearing -= 180
  if (bearing < -90) bearing += 180

  // The trips in world pixels at zoom 0 (web mercator, 512 px tiles), turned
  // so screen-right is +x and screen-down is +y.
  const rad = (bearing * Math.PI) / 180
  const turned = pts.map(p => {
    const x = ((p.lng + 180) / 360) * 512
    const y = ((1 - Math.log(Math.tan(Math.PI / 4 + (p.lat * Math.PI) / 360)) / Math.PI) / 2) * 512
    return { x: x * Math.cos(rad) + y * Math.sin(rad), y: -x * Math.sin(rad) + y * Math.cos(rad) }
  })
  const xs = turned.map(p => p.x)
  const ys = turned.map(p => p.y)
  const [x0, x1, y0, y1] = [Math.min(...xs), Math.max(...xs), Math.min(...ys), Math.max(...ys)]

  // A pinhole camera pitched by `p`, `D` from the centre (MapLibre's
  // vertical field of view, 36.87°, puts it 1.5 heights away): a point on
  // the ground `g` px beyond the centre shows `D g cos p / (D + g sin p)` px
  // above it. Inverted, the ground a screen offset covers.
  const pitch = dry?.pitch ?? tripPitch ?? map.getPitch()
  const p = (pitch * Math.PI) / 180
  const D = 1.5 * h
  const ground = (up: number) => (up * D) / (D * Math.cos(p) - up * Math.sin(p))
  // The box, as offsets from the frame's middle, up and right positive.
  const top = h / 2 - box.y
  const bottom = h / 2 - (box.y + box.height)
  const groundTop = ground(Math.min(top, D * 0.6))
  const groundBottom = ground(bottom)
  const mid = (groundTop + groundBottom) / 2
  // Across, the box is as wide as it looks at its middle depth (nearer is wider).
  const across = (box.width * (D + mid * Math.sin(p))) / D
  const scale = Math.min(across / Math.max(x1 - x0, 1e-9), (groundTop - groundBottom) / Math.max(y1 - y0, 1e-9))
  const zoom = Math.min(16.5, Math.log2(scale))
  const s = 2 ** zoom
  // The camera's centre: the trips' middle, shifted so it lands mid-box.
  const right = ((box.x + box.width / 2 - w / 2) * (D + mid * Math.sin(p))) / D
  const cx = (x0 + x1) / 2 - right / s
  const cy = (y0 + y1) / 2 + mid / s
  const wx = cx * Math.cos(rad) - cy * Math.sin(rad)
  const wy = cx * Math.sin(rad) + cy * Math.cos(rad)
  const center: [number, number] = [
    (wx / 512) * 360 - 180,
    (Math.atan(Math.sinh(Math.PI * (1 - (2 * wy) / 512))) * 180) / Math.PI,
  ]
  const target = { center, zoom, bearing, pitch, padding: { top: 0, bottom: 0, left: 0, right: 0 }, essential: true }
  if (dry) return target
  if (jump) map.jumpTo(target)
  else map.easeTo({ ...target, duration, easing: (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2) })
  return target
}

async function showTrips(ids: string[], frame: EmbedTripFrame = 'trips', jump = false, onlyIfOut = false, duration = 1400, reveal?: number) {
  // A different framing asked for (the walk, then the whole ride) always moves.
  if (frame !== shownFrame) onlyIfOut = false
  shownTrips = ids
  shownFrame = frame
  if (!plan) return
  // The map strategy's own trip drawing (TripGroup), as the app's directions
  // use — but not through the map service, whose own fit and padding
  // handling would fight the framing here.
  cancelAnimationFrame(drawFrame)
  clearTimeout(drawTimer)
  mapStore.getMapStrategy()?.setTrips(plan, new Set(ids))
  if (reveal !== undefined) drawIn(ids, reveal)
  frameTrips(ids, frame, jump, onlyIfOut, duration)
}

/**
 * The shown trips' lines drawn in along their length, one segment after the
 * next, as the camera arrives: the app's own trip layers, their sources'
 * data given a little more of each line every frame or two.
 */
let drawFrame = 0
let drawTimer: ReturnType<typeof setTimeout> | undefined
const DRAW_MS = 1100
function drawIn(ids: string[], delay: number) {
  const map = raw()
  if (!map || !plan) return
  type Pt = { lng: number; lat: number }
  const lines: { source: string; pts: Pt[]; from: number; length: number }[] = []
  let total = 0
  const k = Math.cos(((plan.request?.waypoints?.[0]?.coordinate.lat ?? 40) * Math.PI) / 180)
  const len = (a: Pt, b: Pt) => Math.hypot((b.lng - a.lng) * k, b.lat - a.lat)
  for (const trip of plan.trips.filter(t => ids.includes(t.id))) {
    trip.segments.forEach((seg, i) => {
      const pts = (seg.geometry ?? []) as Pt[]
      if (pts.length < 2) return
      let length = 0
      for (let j = 1; j < pts.length; j++) length += len(pts[j - 1]!, pts[j]!)
      lines.push({ source: `trip-${trip.id}-segment-${i}`, pts, from: total, length })
      total += length
    })
  }
  if (!total) return
  const feature = (coords: number[][]) => ({ type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: coords } })
  /** Each line cut to how far along the whole trip `d` is. */
  const show = (d: number) => {
    for (const l of lines) {
      const src = map.getSource(l.source)
      if (!src?.setData) continue
      const upto = d - l.from
      if (upto >= l.length) {
        src.setData(feature(l.pts.map(p => [p.lng, p.lat])))
        continue
      }
      const coords: number[][] = [[l.pts[0]!.lng, l.pts[0]!.lat]]
      let run = 0
      for (let j = 1; j < l.pts.length && upto > 0; j++) {
        const a = l.pts[j - 1]!, b = l.pts[j]!
        const step = len(a, b)
        if (run + step >= upto) {
          const f = (upto - run) / step
          coords.push([a.lng + (b.lng - a.lng) * f, a.lat + (b.lat - a.lat) * f])
          break
        }
        coords.push([b.lng, b.lat])
        run += step
      }
      if (coords.length < 2) coords.push(coords[0]!)
      src.setData(feature(coords))
    }
  }
  show(0)
  drawTimer = setTimeout(() => {
    const start = performance.now()
    let last = 0
    const tick = (now: number) => {
      const t = Math.min(1, (now - start) / DRAW_MS)
      // Every other frame is plenty: each update re-tiles the lines.
      if (t >= 1 || now - last > 30) {
        last = now
        const e = 1 - (1 - t) ** 3
        show(e * total)
      }
      if (t < 1) drawFrame = requestAnimationFrame(tick)
    }
    drawFrame = requestAnimationFrame(tick)
  }, delay)
}

// ---- Places: search results drawn as the app draws them ------------------------

/**
 * Places a component's search found, as the app's search results: the
 * search store's results, which the app's own search-results layer draws
 * (a marker per place in its category's colour, the hovered one raised).
 */
const searchStore = useSearchStore()
let places: { pts: { lng: number; lat: number }[] } | null = null

function setPlaces(found: Place[], center: [number, number], hovered: string | null | undefined, jump: boolean, duration = 1400) {
  searchStore.setSearchResults(found)
  searchStore.setHoveredPlace(hovered ?? null)
  const pts = found.flatMap(p => (p.geometry?.value?.center ? [p.geometry.value.center] : []))
  places = { pts: [{ lng: center[0], lat: center[1] }, ...pts] }
  // Nearer than a street's width, and it is one point: frame a block round it.
  if (pts.length < 2) {
    const d = 0.002
    places.pts.push({ lng: center[0] - d, lat: center[1] - d }, { lng: center[0] + d, lat: center[1] + d })
  }
  frameAround(places.pts, jump, false, false, duration)
}

function clearPlaces() {
  places = null
  searchStore.setSearchResults([])
  searchStore.setHoveredPlace(null)
}

function clearPlan() {
  plan = null
  shownTrips = []
  mapStore.getMapStrategy()?.unsetTrips()
  for (const id of PIN_IDS) mapStore.getMapStrategy()?.removeMarker(id)
}

function setPlan(next: TripsResponse, show: string[], frame: EmbedTripFrame = 'trips', jump = false, duration = 1400, reveal?: number) {
  plan = revive(next)
  // Not the directions store: its watchers would plan, fit and pad the map
  // as the app's directions panel does.
  mapStore.getMapStrategy()?.unsetTrips()
  placePins(plan)
  void showTrips(show, frame, jump, false, duration, reveal)
}

// ---- Commands ---------------------------------------------------------------

/**
 * Every name the basemap prints — neighbourhoods, districts, streets, water
 * — off with `places: false`: the app's own settings switch some of them,
 * and the rest are symbol layers of the basemap's own. What the host draws
 * (trips, search results, overlays) is left alone, as are the app's markers.
 */
let basemapNames = true
const OWN_LAYER = /^(trip-|search-result|embed-overlay|route-)/
let hiddenNames: string[] = []
function applyBasemapNames() {
  const map = raw()
  if (!map?.getStyle?.()) return
  if (basemapNames) {
    for (const id of hiddenNames) if (map.getLayer(id)) map.setLayoutProperty(id, 'visibility', 'visible')
    hiddenNames = []
    return
  }
  for (const layer of map.getStyle().layers ?? []) {
    if (layer.type !== 'symbol' || OWN_LAYER.test(layer.id) || hiddenNames.includes(layer.id)) continue
    if ((layer.layout?.visibility ?? 'visible') === 'none') continue
    map.setLayoutProperty(layer.id, 'visibility', 'none')
    hiddenNames.push(layer.id)
  }
}

/** Development: how long after a scene's command the map has every tile it needs (`?debug-settle`). */
function settleLog(what: string) {
  if (!params.has('debug-settle')) return
  const t = performance.now()
  const map = raw()
  setTimeout(() => map?.once('idle', () => console.info(`[embed] ${what} settled in ${Math.round(performance.now() - t)}ms`)), 50)
}

function run(cmd: EmbedCommand) {
  const map = raw()
  switch (cmd.type) {
    case 'camera': {
      if (!map) return
      const target = {
        ...cmd.camera,
        duration: cmd.mode === 'jump' ? 0 : cmd.duration ?? 4000,
        // A showcase is the one place a reduced-motion visitor should still
        // see the camera arrive — the host decides whether to move at all.
        essential: true,
      }
      if (cmd.mode === 'jump') {
        // A host driving the camera frame by frame (scroll, drift) sends its
        // next jump when this one has arrived. Arrived means drawn, not just
        // set: reported after the frame that renders it, so a heavy view (a
        // city in 3D) slows the host down instead of a backlog of jumps
        // piling up behind it.
        track(map, target)
        requestAnimationFrame(() => send({ type: 'arrived', id: cmd.id, camera: camera() }))
        return
      }
      map.once('moveend', () => send({ type: 'arrived', id: cmd.id, camera: camera() }))
      if (cmd.mode === 'fly') map.flyTo({ ...target, curve: 1.6 })
      else map.easeTo({ ...target, easing: (t: number) => t * t * (3 - 2 * t) })
      return
    }
    case 'stop':
      map?.stop()
      return
    case 'hello':
      if (loaded) send({ type: 'ready' })
      return
    case 'theme':
      themeStore.isDark = cmd.theme === 'dark'
      // The cloud cover is drawn for the night basemap; over the day one it
      // reads as dark blotches.
      globeSkyOptions.clouds = cmd.theme === 'dark' && wantsClouds
      return
    case 'projection':
      mapService.setMapProjection(cmd.projection === 'mercator' ? MapProjection.MERCATOR : MapProjection.GLOBE)
      return
    case 'overlay':
      overlays.set(cmd.overlay.id, cmd.overlay)
      drawOverlay(cmd.overlay)
      return
    case 'clear-overlay':
      removeOverlay(cmd.id)
      return
    case 'layers':
      setLayers(cmd.show, cmd.hide)
      return
    case 'preload':
      preloader.add(cmd.camera, cmd.layers)
      return
    case 'trips':
      settleLog('trips')
      // Framed here, with the panel's latest place: no separate re-frame for it.
      clearTimeout(reframeTimer)
      tripPitch = cmd.pitch
      setPlan(cmd.plan as unknown as TripsResponse, cmd.show, cmd.frame, cmd.jump, cmd.duration ?? 1400, cmd.reveal)
      return
    case 'clear-trips':
      clearPlan()
      return
    case 'places':
      settleLog('places')
      clearTimeout(reframeTimer)
      if (cmd.pitch !== undefined) tripPitch = cmd.pitch
      setPlaces(cmd.places as unknown as Place[], cmd.center, cmd.hovered, false, cmd.duration ?? 1400)
      return
    case 'hover-place':
      searchStore.setHoveredPlace(cmd.id)
      return
    case 'clear-places':
      clearPlaces()
      return
    case 'show-trips':
      if (cmd.pitch !== undefined) tripPitch = cmd.pitch
      // Hovering down a list of trips between the same two places: mostly
      // they fit the view already, and refitting each one swings the camera.
      void showTrips(cmd.ids, cmd.frame, false, (cmd.frame ?? 'trips') === 'trips')
      return
    case 'preload-scene': {
      // A chapter's scene, warmed before it is shown: the tiles where its
      // camera will be, worked out as it will be framed.
      const pts = cmd.plan
        ? framePoints(cmd.show ?? [], cmd.frame ?? 'trips', cmd.plan as unknown as TripsResponse)
        : [
            ...(cmd.center ? [{ lng: cmd.center[0], lat: cmd.center[1] }] : []),
            ...((cmd.places ?? []) as unknown as Place[]).flatMap(p => (p.geometry?.value?.center ? [p.geometry.value.center] : [])),
          ]
      const target = frameAround(pts, false, false, !!cmd.plan, 0, { free: cmd.free ?? null, pitch: cmd.pitch })
      if (target) preloader.add({ center: target.center, zoom: target.zoom, pitch: target.pitch, bearing: target.bearing })

      return
    }
    case 'map-detail':
      if (cmd.pois !== undefined) mapService.togglePoiLabels(cmd.pois)
      if (cmd.transit !== undefined) mapService.toggleTransitLabels(cmd.transit)
      if (cmd.objects !== undefined) mapService.toggle3dObjects(cmd.objects)
      if (cmd.roads !== undefined) mapService.toggleRoadLabels(cmd.roads)
      if (cmd.places !== undefined) {
        mapService.togglePlaceLabels(cmd.places)
        basemapNames = cmd.places
        applyBasemapNames()
      }
      return
    case 'obstruction': {
      const was = freeRect ?? obstruction
      obstruction = cmd.rect
      freeRect = cmd.free ?? null
      const now = freeRect ?? obstruction
      const same = was && now && ['x', 'y', 'width', 'height'].every(k => Math.abs((was as never)[k] - (now as never)[k]) < 4)
      // The panel moved or grew (a list arriving in it): frame what is shown
      // in what it now leaves free.
      if ((plan || places) && !same) {
        clearTimeout(reframeTimer)
        reframeTimer = setTimeout(() => {
          if (plan) frameTrips(shownTrips, shownFrame, false, false)
          else if (places) frameAround(places.pts, false, false, false)
        }, 150)
      }
      return
    }
  }
}

function onMessage(e: MessageEvent) {
  if (!EMBED_ORIGINS.includes(e.origin)) return
  if (e.data?.channel !== EMBED_CHANNEL) return
  try {
    run(e.data as EmbedCommand)
  } catch (err) {
    send({ type: 'error', message: String((err as Error)?.message ?? err) })
  }
}

// ---- Lifecycle --------------------------------------------------------------

const offLoad = () => mapEventBus.off('load', onLoad)
const offStyle = () => mapEventBus.off('style.load', onStyleLoad)

/** Whether the map has loaded: `ready` has gone out, and goes again on `hello`. */
let loaded = false

function onLoad() {
  if (!interactive) {
    const map = raw()
    for (const handler of ['scrollZoom', 'boxZoom', 'dragRotate', 'dragPan', 'keyboard', 'doubleClickZoom', 'touchZoomRotate', 'touchPitch']) {
      map?.[handler]?.disable?.()
    }
  }
  // Ready once the opening view is the one asked for: the night side's
  // shading on the map and drawn, when it was asked for, rather than a bare
  // globe that then changes. (It comes with the first style load, since the
  // map starts after the URL's layers are set; the wait is a safety net.)
  const wantsNight = (params.get('layers') ?? '').includes('daynight')
  const started = performance.now()
  const check = () => {
    const map = raw()
    const there = !wantsNight || !!map?.getLayer?.(DAYNIGHT_LAYER_ID)
    if (!there && performance.now() - started < 6000) return void setTimeout(check, 100)
    const go = () => {
      if (loaded) return
      loaded = true
      send({ type: 'ready' })
    }
    map?.once('idle', go)
    setTimeout(go, 400)
  }
  void urlLayers.then(check)
}

function onStyleLoad() {
  for (const o of overlays.values()) drawOverlay(o)
  hiddenNames = []
  if (!basemapNames) void nextTick(applyBasemapNames)
  // A rebuilt style has lost the trip lines; the pins are markers and stay.
  if (plan) {
    mapStore.getMapStrategy()?.unsetTrips()
    void nextTick(() => plan && mapStore.getMapStrategy()?.setTrips(plan, new Set(shownTrips)))
  }
}

onMounted(() => {
  window.addEventListener('message', onMessage)
  mapEventBus.on('load', onLoad)
  mapEventBus.on('style.load', onStyleLoad)
  // After the URL's layers are in the store (a small chunk, loading alongside
  // the map's own code): the map draws the store's layers at its first style
  // load and only reacts to the store again at the next one, so a layer set
  // later (the night side, say) would wait for some unrelated style rebuild.
  void urlLayers.then(() => {
    if (container.value) mapService.initializeMap(container.value, MapEngine.MAPLIBRE)
  })
})

onBeforeUnmount(() => {
  window.removeEventListener('message', onMessage)
  offLoad()
  offStyle()
  mapService.destroy()
})
</script>

<template>
  <div
    ref="container"
    class="h-full w-full"
    :class="!interactive && 'pointer-events-none'"
  />
</template>
