/**
 * Portolan transit renderer.
 *
 * Streams portolan's MVT pyramids (served by barrelman, reached through
 * the parchment server proxy at /proxy/portolan/*) and renders them the
 * way portolan's own atlas viewer does. Structural port of the tile mode
 * in portolan/web/src/views/MapView.vue — line references throughout.
 *
 * Renders on both engines. The maplibre-gl transit fork adds two things
 * nothing else has — `line-offset` eased along `['line-progress']`, and
 * `symbol-anchor-offset` — and with them the junction ramps slide between
 * slots and the caterpillars hang their bullets off the line. Mapbox (or
 * an unpatched maplibre) still draws the whole network, because
 * `line-offset` is data-driven there too: bundles ride their slots, the
 * ramps hold a fixed midpoint offset instead of easing, and the
 * caterpillars are omitted. Degraded, never absent.
 *
 * OFF by default. The product switch is the Transit layer group's master
 * toggle (portolan.store watches it and drives init/teardown); the
 * localStorage flag below survives as a dev escape hatch, OR'd in so a
 * dev box can force the feature on without touching the group:
 *
 *     localStorage.setItem('parchment.portolan-transit', '1'); location.reload()
 *
 * Rendering architecture (MapView.vue:1288-1512):
 *  - one vector source per merged tier (/_local for city systems,
 *    /_intercity for rail that crosses countries; each feature tagged
 *    `_feed`) and one per feed left out of both, built from /proxy/portolan/index.json alone (bounds +
 *    maxzoom ride in the index; the tile template is fixed);
 *  - steady ribbons render straight off the vector tiles, one layer per
 *    feed, each tile drawing the band of its own zoom (TILE_BAND_FILTER);
 *  - transitions/bridges render off the vector tiles too: the tiler ships
 *    each one whole into every tile it touches, so the fork can ease its
 *    offset over ['line-progress'] without GeoJSON lineMetrics;
 *  - symbols (stations/markers/cat) hydrate into one GeoJSON source too:
 *    cats carry JSON-encoded anchor vectors and stations need
 *    client-computed icon/brow/nrows props;
 *  - layer order bottom→top: steady ribbons < transition/bridge ramps <
 *    symbols;
 *  - the service-time filter and class toggles ride layer filters on the
 *    ribbons (acts bit test, scalar mode) and a JS gate on the hydrated
 *    symbols — symbols must never see the layer filters or they gate twice.
 */

import { routeBandLift } from '@/lib/map/style/layer-slots'
import { withElevationFormat } from '@/lib/map-elevation/elevated-lines'
import { getVersion } from 'maplibre-gl'
import { networkDim } from '@/lib/transit/portolan/isolation-tuning'
import {
  ensureMerged,
  ensureRegions,
  isMergedSaved,
  proxyBase,
  type PortolanMerged,
} from '@/services/transit/portolan/portolan-client.service'
import { watch } from 'vue'
import { isOffline } from '@/lib/connectivity'
import {
  featureFeed,
  isMergedTier,
  MERGED_TIERS,
  mergedTileTemplate,
  perFeedRegions,
} from '@/lib/transit/portolan-merged'
import { addImageDrawer } from '@/lib/map/images/missing-images'
import router from '@/router'
import { AppRoute } from '@/router/app-route'
import { useLayersStore } from '@/stores/layers/layers.store'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { MapEngine, MapTheme } from '@/types/map.types'
import { TRANSIT_LAYER, type ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import { ResselNetwork } from './ressel-transit'
import { layerGroups } from '@/lib/map-style'
import { PORTOLAN_CLASSES, type PortolanIndexEntry, type PortolanStyleSet } from '@/types/portolan.types'
import {
  darkFromLightPreset,
  LABEL_TEXT_DARK_MAP,
  labelFontFor,
  labelPaintFor,
  FERRY_LINE,
  ribbonColorWithAlpha,
  type Expr,
  actsFilterExpr,
  classFilterExpr,
  composeFilter,
  modeExprs,
  modeStyle,
  pickRouteToken,
} from '@/lib/transit/portolan/expressions'
import { cssFontFor, drawPortolanImage, estRows, estRowsFromAdvances } from '@/lib/transit/portolan/images'
import { glyphAdvances } from '@/lib/transit/portolan/glyphs'
import { TRANSIT_GROUP_ID, stopTargetFor } from '@/lib/transit/portolan/class-groups'
import { firstLabelLayerId } from '@/lib/transit/portolan/anchors'
import { planMounts } from '@/lib/transit/portolan/mounts'
import { resolveRouteRef } from '@/services/transit/portolan/portolan-routes.service'
import { routeRefFor, type PortolanRouteRef } from '@/lib/transit/portolan/route-ref'
import { isolationOffset, isolationOpacity, isolationWidth, type IsolationView } from '@/lib/transit/portolan/isolation'
import { routeTokenCandidates } from '@/lib/transit/portolan/route-token'
import { drawableRoutes, drawnLines, drawnRoutesSignature, drawnStationFeatures } from '@/lib/transit/portolan/drawn-routes'
import {
  labelsItsOwnName,
  mergeStopService,
  parseCatAnchors,
  prepareSymbol,
  shownSymbols,
  stopServiceSignature,
  symbolKey,
  type StopService,
} from '@/lib/transit/portolan/station-symbols'
import {
  feedRibbonLayers,
  ribbonVariant,
  routeLineLayer,
  routeLineSource,
  type FerryPaint,
  type RibbonLayer,
} from '@/lib/transit/portolan/ribbon-layers'
import {
  bulletRowImage,
  LABEL_FONT,
  markerSize,
  STATION_LABELS,
  STATION_MARKERS,
  STATION_ZOOM,
  symbolLayers,
} from '@/lib/transit/portolan/symbol-layers'
import { mapPoiClickPolicy } from '@/lib/map/interaction/map-poi-interaction'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { routeHex } from '@/lib/transit/transit-bullets'
import {
  SRC_STATIONS,
  SRC_ISOLATED_LINE,
  ISOLATED_LINE,
  ISOLATED_LINE_GHOST,
  SRC_DRAWN_LINES,
  DRAWN_LINES,
  DRAWN_LINES_GHOST,
  TILE_SOURCE_PREFIX,
  srcTiles,
  feedOfSource,
  ferryId,
  BASEMAP_FERRY_LAYERS,
  STOP_CLICK_LAYERS,
  ROUTE_CLICK_LAYERS,
  ghostId,
} from '@/lib/transit/portolan/layer-ids'
import {
  type PortolanTripLeg,
  type PortolanDrawnRoute,
} from '@/lib/transit/portolan/portolan-transit.types'

const FLAG_KEY = 'parchment.portolan-transit'

const EMPTY_FC = { type: 'FeatureCollection', features: [] } as any

// Labels use the Geist stacks the basemap styles serve. Stop names run a weight
// heavier than basemap labels; Geist has no italic face, so italic is Regular.


/** The style-based map the network is on; null on Ressel, which draws it itself. */
let map: any = null
let ressel: ResselNetwork | null = null
let activeStrategy: MapStrategy | null = null

/**
 * Whether the engine under us can ease `line-offset` along
 * `['line-progress']` and place symbols with `symbol-anchor-offset` —
 * the two things only the maplibre transit fork has.
 *
 * Mapbox draws the network perfectly well without them: `line-offset` is
 * data-driven there too, so bundles still ride their slots. What it
 * cannot do is ease that offset ALONG a line (the junction ramps) or
 * hang bullets off an anchor vector (the caterpillars). Those degrade —
 * ramps at a fixed offset, no caterpillars — rather than taking the
 * whole transit map down with them.
 */
let forkOffsets = false

/** The engine under us. Mapbox lights its 3D scene, so flat overlays need
 *  an emissive strength or they read as shaded surfaces; MapLibre has no
 *  such property and rejects it. */
let engine: MapEngine = MapEngine.MAPLIBRE

/**
 * Whether the BASEMAP is dark, taken from the strategy option that built
 * the style.
 *
 * Not `useThemeStore()`: that is the app chrome's theme, and a dark UI
 * over a light map is a real configuration. Not
 * `useMapStore().settings.theme` either — map.service spreads the settings
 * and then OVERRIDES theme from the app's dark ref when it constructs the
 * strategy, so the stored value is stale the moment they disagree. The
 * strategy's own options.theme is the value handed to buildMapStyle, and
 * setMapTheme keeps it current, so it is the one that matches the pixels.
 */
let themeDark = false

/** Whether the labels currently ON the map are lettered for a dark
 *  basemap — the value a theme change has to disagree with before
 *  anything is repainted. null until they are first lettered. */
let inkDark: boolean | null = null

/** Which measurement the cached `nrows` were made with (font stack plus
 *  the glyph ranges loaded at the time). The first pass runs before the
 *  map has fetched a single glyph, so it is a canvas estimate; this is
 *  what lets the exact one replace it the moment it becomes possible. */
let rowsKey = ''

let listenersBound = false
let boundHandlers: { [event: string]: any } = {}
let boundLayerHandlers: Array<{ event: string; layer: string; fn: any }> = []
let stopConnectivityWatch: (() => void) | null = null
let removeImageDrawer: (() => void) | null = null
let warnedOnce = false

const feedStyles = new Map<string, PortolanStyleSet | null>()

let serviceTime: Date | null = null
let classesOff = new Set<string>()

/**
 * The one route the map is showing, or null for the whole network.
 *
 * Isolation is a DIM here, not a second drawing of the line and not a
 * filter: the ribbons, bullets, stations and labels already on the map
 * are the ones portolan drew, so lifting one route out of them keeps its
 * geometry, its colour and its stops exactly as the network view had
 * them. What the rest of the network gets is a step back rather than the
 * door — a line you are following through a city still reads as part of
 * that city, and the ribbons around it are the context that makes the
 * transfer at the next junction visible.
 *
 * Full strength is reserved for the route AS IT RUNS at this hour: the
 * per-route mask decides, so a stretch this line does not run right now
 * dims back into the network with everything else.
 */
let isolatedRoute: string | null = null

/**
 * Whether the whole network is stepped back behind something drawn over
 * it — an itinerary's own line, which is its own layer and not a ribbon.
 *
 * Unlike isolation there is no favoured route: everything dims together.
 * It lives HERE rather than as a paint override from outside because the
 * ribbons mount progressively as tiles hydrate, and on MapLibre each one
 * is two layers. Anything painted over them from outside catches only the
 * layers that happened to exist at that instant; folded into the opacity
 * expression, every ribbon is born dimmed and stays dimmed across rebuilds.
 */
let networkDimmed = false

/**
 * Whether the network is out of the way entirely, rather than merely
 * stepped back — a trip that rides no transit at all, where the ribbons
 * are not context for the line on top of them but clutter beside it.
 */
let networkHidden = false

/**
 * How far the rest of the network steps back while one route is isolated.
 * Low enough to read as background, high enough that the network is still
 * legibly there.
 *
 * Higher on a dark map: the same alpha buys far less contrast against a
 * near-black basemap than against a pale one, so a dim that reads as
 * "stepped back" in daylight reads as "gone" at night.
 */
const isolationDim = () => networkDim(themeDark)

// each ribbon layer's STRUCTURAL filter (band_min/kind), recorded at
// creation: the time/class clauses combine with it via ['all', …] and
// detach by restoring exactly this (MapView.vue:162-165)
const structuralFilter = new Map<string, Expr>()

// each ribbon layer's base colour, opacity and width as it was built, so
// the isolation dim and width boost re-derive from the original rather
// than stacking on the last dimmed value
const ribbonPaint = new Map<
  string,
  { color: Expr; opacity: Expr; width: Expr; offset: Expr; ghost: boolean }
>()

let stationsRaw: any | null = null
let hydratedKeys = new Set<string>()
let hydratedTiles: string | null = null
let hydrateQueued = 0

function clearMounts() {
  mounted.clear()
  rampLayers.clear()
  if (syncQueued) {
    clearTimeout(syncQueued)
    syncQueued = 0
  }
}

function clearHydration() {
  hydratedKeys = new Set()
  hydratedTiles = null
  stationsRaw = null
}

export function usePortolanTransitService() {
  return {
    isPortolanTransitEnabled,
    initializePortolanTransit,
    restylePortolanTransit,
    teardownPortolanTransit,
    setServiceTime: thenTellRessel(setServiceTime),
    setClassVisibility: thenTellRessel(setClassVisibility),
    setIsolatedRoute: thenTellRessel(setIsolatedRoute),
    setNetworkDim: thenTellRessel(setNetworkDim),
    setNetworkHidden: thenTellRessel(setNetworkHidden),
    setIsolatedRouteStops: thenTellRessel(setIsolatedRouteStops),
    setIsolatedRouteGeometry: thenTellRessel(setIsolatedRouteGeometry),
    setTripLegs: thenTellRessel(setTripLegs),
    setDrawnRoutes: thenTellRessel(setDrawnRoutes),
    setStopService: thenTellRessel(setStopService),
    portolanRouteToken,
    portolanTransitActive,
  }
}

const thenTellRessel = <A extends unknown[]>(set: (...args: A) => void) => (...args: A) => {
  set(...args)
  tellRessel()
}

function tellRessel() {
  ressel?.update({
    route: isolatedRoute,
    routeStops: isolatedStops,
    routePath: isolatedGeometry,
    routeColor: isolatedGeometryColor,
    dimmed: networkDimmed,
    hidden: networkHidden,
    legs: tripLegs,
    drawn: drawnRoutes,
    boards: stopService,
    time: serviceTime,
    classesOff,
  })
}

/**
 * Show one route, or the whole network again.
 *
 * The route id is the source feed's own GTFS `route_id`, which is what
 * the tiles carry and what the departure board asks the route detail for
 * — the two vocabularies happen to be one vocabulary, because both come
 * off the same feed.
 */
function setIsolatedRoute(routeId: string | null) {
  const next = routeId || null
  if (isolatedRoute === next) return
  isolatedRoute = next
  syncIsolatedLine()
  applyRibbonDim()
  applyStations()
  applyStationZoomRelax()
  applyStationScale()
}

/** Step the whole network back, or restore it. */
function setNetworkDim(on: boolean) {
  if (networkDimmed === on) return
  networkDimmed = on
  applyRibbonDim()
  applyStationDim()
}

/** Take the whole network off the map, or put it back. */
function setNetworkHidden(on: boolean) {
  if (networkHidden === on) return
  networkHidden = on
  applyNetworkVisibility()
}

/** Nothing else in the renderer touches layout visibility, so this can own
 *  it outright: class toggles gate through filters, station zooms through
 *  setLayerZoomRange. */
function applyNetworkVisibility() {
  if (!map) return
  const v = networkHidden ? 'none' : 'visible'
  let layers: any[] = []
  try {
    layers = styleLayers()
  } catch {
    return // style not ready — the mount path re-applies
  }
  for (const layer of layers) {
    if (!layer.id.startsWith('portolan-')) continue
    try {
      map.setLayoutProperty(layer.id, 'visibility', v)
    } catch {
      // layer went away mid-sweep
    }
  }
}

/** Stops on the isolated route's RUNNING path, [lng, lat]. */
let isolatedStops: [number, number][] | null = null
let isolatedStopsSig = ''

/**
 * Tell the map which stops the isolated line is actually making.
 *
 * The tiles answer "is this route awake here" from activity masks baked at
 * build time, which is right every ordinary day and wrong on the
 * interesting ones — a parade sends the 4 local down Eastern Pkwy and no
 * tile knows it. The route panel already computes the real path from the
 * boards and the agency's alerts, so the map takes that as the authority
 * while a route is isolated: a station shows when it structurally carries
 * the route AND sits on the path. Without a path (none loaded yet), the
 * masks keep answering.
 *
 * Matching is by distance, because the tiles' merged stations and the
 * feed's platforms share no id — only a place.
 */
function setIsolatedRouteStops(points: [number, number][] | null) {
  const next = points && points.length ? points : null
  const sig = next ? next.map(p => p.join(',')).join(';') : ''
  if (sig === isolatedStopsSig) return
  isolatedStopsSig = sig
  isolatedStops = next
  if (isolatedRoute) applyStations()
}

/**
 * The legs of the itinerary on the map, or null for none.
 *
 * A trip is NOT an isolation: its own polyline is the subject and the
 * ribbons only step back behind it (see the trip isolation service). But
 * a line drawn with nothing on it is a coloured stripe — the stations it
 * calls at, their names and the bullets that say which line this is are
 * what make it a journey. So the stops narrow exactly as they do under
 * isolation, to the legs' own, and keep full strength while the ribbons
 * dim.
 */
let tripLegs: PortolanTripLeg[] | null = null
let tripLegsSig = ''

function setTripLegs(legs: PortolanTripLeg[] | null) {
  const next = legs?.length ? legs : null
  const sig = next
    ? next.map(l => `${l.routes.join('+')}@${l.stops.length}`).join(';')
    : ''
  if (sig === tripLegsSig) return
  tripLegsSig = sig
  tripLegs = next
  applyStations()
  applyStationZoomRelax()
  applyStationScale()
  applyStationDim()
}

/** Whether the symbols on the map have been narrowed to one line or one
 *  itinerary — in which case they are the subject of the view, not the
 *  network's own thinning-by-zoom crowd. */
function stopsNarrowed(): boolean {
  return !!isolatedRoute || !!tripLegs || !!drawnRoutes
}

/** The running span's geometry, when it differs from the tiles', plus a
 *  colour to fall back on if no loaded tile feature carries the route. */
let isolatedGeometry: [number, number][] | null = null
let isolatedGeometryColor: string | null = null
let isolatedGeometrySig = ''

/**
 * Hand portolan the isolated line's REAL geometry, when the tiles' own is
 * wrong.
 *
 * The tiles draw every track the timetable gives the route, which is
 * right until the day the timetable is the thing that's wrong: a Sunday
 * schedule ran the 4 to New Lots while the parade turned every train at
 * Utica. No filter can end a tile feature early, so when a break is
 * confirmed the ribbon boost stands down (the route's tile ribbon dims
 * into the network with everything else) and portolan draws the span
 * itself — same colour, same class width and opacity, same isolation
 * boost, same place in the layer stack. The stations, bullets, labels and
 * taps never leave portolan at all.
 */
function setIsolatedRouteGeometry(
  coords: [number, number][] | null,
  fallbackColor?: string | null,
) {
  const next = coords && coords.length >= 2 ? coords : null
  const sig = next
    ? `${next.length}:${next[0].join(',')}:${next[next.length - 1].join(',')}`
    : ''
  // Re-sync even on an unchanged span if the layers are gone — a style
  // teardown removes them without this module hearing about it.
  if (sig === isolatedGeometrySig && (!next || map?.getLayer(ISOLATED_LINE))) return
  isolatedGeometrySig = sig
  isolatedGeometry = next
  isolatedGeometryColor = fallbackColor ? routeHex(fallbackColor) : null
  if (hydrationReady()) {
    syncIsolatedLine()
    applyRibbonDim()
  }
}

/** The paint the tiles would have given this line: its colour from the
 *  ribbon feature that carries the token, its width/opacity from the
 *  owning feed's class manifest. */
function isolatedLineStyle(): { color: string; w: number; o: number } {
  const fallback = { color: isolatedGeometryColor ?? '#007cbf', w: 1, o: 1 }
  if (!map || !isolatedRoute) return fallback
  for (const sid of tileSourceIds()) {
    if (!map.getSource(sid)) continue
    for (const f of map.querySourceFeatures(sid, { sourceLayer: 'ribbons' })) {
      const routes = `,${f.properties?.routes ?? ''},`
      if (!routes.includes(`,${isolatedRoute},`)) continue
      const st = styleForFeed(feedOfSource(sid))
      const m = modeStyle(st, f.properties?.mode as string)
      return {
        color: f.properties?.route_color
          ? `#${f.properties.route_color}`
          : fallback.color,
        w: m.width,
        o: m.opacity,
      }
    }
  }
  return fallback
}

function removeIsolatedLine() {
  if (!map) return
  for (const id of [ISOLATED_LINE_GHOST, ISOLATED_LINE]) {
    if (map.getLayer(id)) map.removeLayer(id)
  }
  if (map.getSource(SRC_ISOLATED_LINE)) map.removeSource(SRC_ISOLATED_LINE)
}

/**
 * Keep the override line in step with (isolatedRoute, isolatedGeometry).
 *
 * Built the way addRibbonLayer builds a ribbon — same caps, the ribbons'
 * width curve at the class width with the isolation boost folded in, the
 * class opacity, and on MapLibre the same solid-below-buildings /
 * ghost-above-buildings pair (Mapbox gets the slot + occlusion form).
 * Inserted at the top of the ribbon stack, under every symbol, so the
 * line reads as one more ribbon and the stations keep drawing over it.
 */
function syncIsolatedLine() {
  if (!map) return
  if (!isolatedRoute || !isolatedGeometry) {
    removeIsolatedLine()
    return
  }
  const { color, w, o } = isolatedLineStyle()
  removeIsolatedLine()
  addRouteLine(
    { source: SRC_ISOLATED_LINE, line: ISOLATED_LINE, ghost: ISOLATED_LINE_GHOST },
    [{ coordinates: isolatedGeometry, color }],
    w,
    o,
  )
}

/**
 * One or more lines drawn the way addRibbonLayer draws a ribbon — same
 * caps, the ribbons' width curve at the class width with the isolation
 * boost folded in, the class opacity, and on MapLibre the same
 * solid-below-buildings / ghost-above-buildings pair (Mapbox gets the slot
 * + occlusion form). Inserted at the top of the ribbon stack, under every
 * symbol, so the line reads as one more ribbon and the stations keep
 * drawing over it.
 */
function addRouteLine(
  ids: { source: string; line: string; ghost: string },
  lines: { coordinates: [number, number][]; color: string }[],
  w: number,
  o: number,
) {
  addSource(ids.source, routeLineSource(lines))
  if (engine === MapEngine.MAPBOX) {
    addLayer(routeLineLayer(ids.line, ids.source, w, o, 'mapbox'))
    return
  }
  const buildings = buildingLayer()
  addLayer(routeLineLayer(ids.line, ids.source, w, o, 'solid'), buildings ?? firstLabelLayer())
  if (!buildings) return
  addLayer(routeLineLayer(ids.ghost, ids.source, w, o, 'ghost'), firstLabelLayer(buildings))
}

let drawnRoutes: PortolanDrawnRoute[] | null = null
let drawnRoutesSig = ''

function setDrawnRoutes(routes: PortolanDrawnRoute[] | null) {
  const next = drawableRoutes(routes)
  const sig = drawnRoutesSignature(next)
  // Re-sync even on an unchanged set if the line went with a style teardown.
  const lineGone = next.some(r => r.coordinates) && !map?.getLayer?.(DRAWN_LINES)
  if (sig === drawnRoutesSig && !lineGone) return
  drawnRoutesSig = sig
  drawnRoutes = next.length ? next : null
  if (!hydrationReady()) return
  syncDrawnLines()
  applyStations()
  applyStationZoomRelax()
  applyStationScale()
  applyStationDim()
}

function removeDrawnLines() {
  if (!map) return
  for (const id of [DRAWN_LINES_GHOST, DRAWN_LINES]) {
    if (map.getLayer(id)) map.removeLayer(id)
  }
  if (map.getSource(SRC_DRAWN_LINES)) map.removeSource(SRC_DRAWN_LINES)
}

function syncDrawnLines() {
  if (!map) return
  removeDrawnLines()
  const lines = drawnLines(drawnRoutes)
  if (!lines.length) return
  addRouteLine(
    { source: SRC_DRAWN_LINES, line: DRAWN_LINES, ghost: DRAWN_LINES_GHOST },
    lines,
    1,
    1,
  )
}

/**
 * Which lines are running at which stops, as the departure boards answer it.
 *
 * The tiles carry the TIMETABLE — an activity mask per route, baked at build
 * time — and that is the wrong authority on the days worth asking about. At
 * Crown Hts–Utica Av the masks say the 2, 3, 4 and 5 are all awake at six on
 * a Monday evening, which is what the schedule says; the boards say a holiday
 * timetable and a parade reroute leave the 3 and the 4. The stop list has
 * believed the boards for a while now. This is how the map hears them.
 *
 * Keyed by bare stop id — a station's `gtfs_ids` carry the feed's own ids for
 * the station and both its platforms, so either level matches. A stop absent
 * from the map was never asked about, and nothing is claimed about it.
 */
let stopService: StopService | null = null
let stopServiceSig = ''
/** Per publisher, so an opened line and an opened station can both answer
 *  without erasing each other on the way in or out. */
const stopServiceBySource = new Map<string, StopService>()

function setStopService(source: string, running: Map<string, Set<string>> | null) {
  if (running?.size) stopServiceBySource.set(source, running)
  else stopServiceBySource.delete(source)

  const next = mergeStopService(stopServiceBySource.values())
  const sig = stopServiceSignature(next)
  if (sig === stopServiceSig) return
  stopServiceSig = sig
  stopService = next
  applyStations()
}

function applyStationScale() {
  if (!map?.getLayer?.(STATION_MARKERS)) return
  map.setLayoutProperty(STATION_MARKERS, 'icon-size', markerSize(stopsNarrowed()))
}

function applyStationZoomRelax() {
  if (!map?.style) return
  const narrowed = stopsNarrowed()
  for (const [id, z] of Object.entries(STATION_ZOOM)) {
    if (!map.getLayer(id)) continue
    map.setLayerZoomRange(id, narrowed ? z.narrowed : z.usual, 24)
  }
  if (map.getLayer(STATION_LABELS)) map.setLayoutProperty(STATION_LABELS, 'icon-image', bulletRowImage(narrowed))
}

/** Whether the portolan layers are on the map at all — the cheap check,
 *  before the one that walks tiles. */
function portolanTransitActive(): boolean {
  return !!ressel || (!!map && hydrationReady())
}

/**
 * What portolan calls this route around here, or null if it does not draw
 * it.
 *
 * Asked before isolating, because the answer decides which renderer runs:
 * portolan has the rail-ish feeds it has built, and a bus route in a city
 * with no pyramid must still get the old shape-and-circles view rather
 * than an empty map. It reads the tiles already loaded — after the map has
 * fitted the route's own bounds, those are the tiles the route is in.
 *
 * It returns the TOKEN rather than a yes, because a group pyramid does not
 * use the feed's own route ids. A build that merges eleven feeds cannot let
 * "2" mean the IRT Seventh Avenue line and a Metro-North branch at once, so
 * every feed after the first is prefixed: the 2 is `f3:2` in
 * northeast-corridor and plain `2` in mta-subway. Matching the bare id
 * found nothing in the group, which is why the 2 fell back to the
 * shape-and-circles view and drew every stop it has ever called at,
 * Livonia Av included.
 */
function portolanRouteToken(
  routeId: string,
  along?: [number, number][],
): string | null {
  if (!routeId) return null
  if (ressel) return ressel.token(routeId, along ?? [])
  if (!map || !hydrationReady()) return null
  const ribbons: any[] = []
  for (const sid of tileSourceIds()) {
    if (!map.getSource(sid)) continue
    ribbons.push(...map.querySourceFeatures(sid, { sourceLayer: 'ribbons' }))
  }
  return pickRouteToken(routeTokenCandidates(ribbons, routeId, along ?? []))
}

/** ON when the Transit layer group's master switch is (its visibility is
 *  the product toggle — portolan.store watches it for init/teardown), OR
 *  when the dev flag is set:
 *  localStorage.setItem('parchment.portolan-transit', '1') */
function isPortolanTransitEnabled(): boolean {
  try {
    if (localStorage.getItem(FLAG_KEY) === '1') return true
  } catch {
    /* storage unavailable — fall through to the group switch */
  }
  try {
    const layersStore = useLayersStore()
    return layersStore.allLayerGroups.some(
      g => g.id === TRANSIT_GROUP_ID && g.visible,
    )
  } catch {
    return false // pinia not up yet (unit tests, early boot)
  }
}

/** Follows a basemap repainted in place: the dims, the station lettering and the ferry lanes all take after it. */
function restylePortolanTransit(mapStrategy: MapStrategy | undefined) {
  if (!mapStrategy?.mapInstance || mapStrategy !== activeStrategy || !map) return
  themeDark = mapStrategy.options.theme === MapTheme.DARK
  if (isolatedRoute || networkDimmed) applyRibbonDim()
  if (networkDimmed) applyStationDim()
  refreshLabelPaint()
  const ferry = basemapFerryPaint().color
  for (const feed of mounted) {
    for (const id of [ferryId(feed), ghostId(ferryId(feed))]) {
      const drawn = ribbonPaint.get(id)
      if (!drawn || !map.getLayer(id)) continue
      drawn.color = ferry
      map.setPaintProperty(id, 'line-color', ferry)
    }
  }
}

/** Idempotent per style: call on every style.load (setStyle drops every
 *  source, layer and image we added — same contract as the other layer
 *  services re-registered from map.service's onStyleLoad). */
function initializePortolanTransit(mapStrategy: MapStrategy | undefined) {
  if (!mapStrategy?.mapInstance || !isPortolanTransitEnabled()) return
  activeStrategy = mapStrategy
  if (mapStrategy.options.engine === MapEngine.RESSEL) {
    initializeOnRessel(mapStrategy.mapInstance as unknown as ResselMapFacade)
    return
  }
  removeFromRessel()
  // Both engines render the network; only the fork renders it in full.
  engine = mapStrategy.options.engine
  themeDark = mapStrategy.options.theme === MapTheme.DARK
  // the dim is theme-dependent — re-derive it rather than leave the light
  // value painted on a dark map
  if (isolatedRoute || networkDimmed) applyRibbonDim()
  if (networkDimmed) applyStationDim()
  const fork =
    mapStrategy.options.engine === MapEngine.MAPLIBRE &&
    getVersion().includes('transit')
  if (!fork) {
    warnOnce(
      'portolan-transit: no variable line-offset on this engine — junction ' +
        'ramps ride a fixed offset and caterpillars are omitted',
    )
  }
  const m = mapStrategy.mapInstance
  if (map !== m || forkOffsets !== fork) {
    forkOffsets = fork
    // engine swap or first run: bind the once-per-map listeners
    unbindListeners()
    map = m
    clearHydration()
    clearMounts()
    bindListeners()
  }
  startBulletClock()
  void sync()
}

function initializeOnRessel(facade: ResselMapFacade) {
  const { engine } = facade
  if (!engine?.transit || ressel?.engine === engine) return
  removeFromRessel()
  unbindListeners()
  map = null
  ressel = new ResselNetwork(engine, proxyBase(), PORTOLAN_CLASSES)
  const onTap = (e: any) => {
    if (useMapToolsStore().rawClickCapture) return
    const ref = refAt(e)
    if (ref) void openRoute(ref)
    if (ref || openStop(e)) e.originalEvent.stopPropagation()
  }
  facade.on('click', TRANSIT_LAYER, onTap)
  const stopWatch = watch(isOffline, () => ressel?.refresh())
  unbindRessel = () => {
    facade.off('click', TRANSIT_LAYER, onTap)
    stopWatch()
  }
  startBulletClock()
  tellRessel()
}

let unbindRessel: (() => void) | null = null

function removeFromRessel() {
  unbindRessel?.()
  unbindRessel = null
  ressel?.remove()
  ressel = null
}

/** The bullets fade by the wall clock when no slider is set, and a mask's
 *  resolution is the hour — so re-apply once each hour turns over. */
let bulletClockTimer: ReturnType<typeof setInterval> | null = null
let bulletClockHour = -1

function startBulletClock() {
  if (bulletClockTimer) return
  bulletClockHour = new Date().getHours()
  bulletClockTimer = setInterval(() => {
    const hour = new Date().getHours()
    if (hour === bulletClockHour) return
    bulletClockHour = hour
    if (serviceTime) return
    applyStations()
    tellRessel()
  }, 60_000)
}

function stopBulletClock() {
  if (bulletClockTimer) clearInterval(bulletClockTimer)
  bulletClockTimer = null
}

function teardownPortolanTransit() {
  stopBulletClock()
  cancelResync()
  removeFromRessel()
  unbindListeners()
  // Not gated on isStyleLoaded() — see styleReady.
  if (map?.style) removeAll()
  map = null
  activeStrategy = null
  isolatedRoute = null
  tripLegs = null
  tripLegsSig = ''
  drawnRoutes = null
  drawnRoutesSig = ''
  clearHydration()
  clearMounts()
  inkDark = null
  rowsKey = ''
  structuralFilter.clear()
  ribbonPaint.clear()
}

/** Filter every portolan layer to the service running at `date`
 *  (feed-local time); null restores the all-service union map. */
function setServiceTime(date: Date | null) {
  serviceTime = date && !Number.isNaN(date.getTime()) ? date : null
  applyTileFilters()
  applyRibbonDim()
  applyStations()
}

/** Toggle portolan mode classes (metro/tram/…/bus). Provided keys are
 *  applied, absent keys keep their state; default is everything on. */
function setClassVisibility(visibility: Record<string, boolean>) {
  const next = new Set(classesOff)
  for (const [cls, on] of Object.entries(visibility)) {
    if (on) next.delete(cls)
    else next.add(cls)
  }
  classesOff = next
  applyTileFilters()
  applyStations()
}

function warnOnce(msg: string) {
  if (warnedOnce) return
  warnedOnce = true
  console.info(msg)
}

/** The place page a tapped stop opens. */
function targetAt(
  e: any,
): { name: string; params: Record<string, string>; query?: Record<string, string> } | null {
  const target = stopTargetFor(e.features?.[0]?.properties)
  if (!target) return null
  // Tapping the merged label asks about the interchange, so the panel is
  // told to open all of it; tapping one corridor's marker still opens the
  // single station it sits on.
  const query = target.complex ? { complex: '1' } : undefined
  return target.kind === 'osm'
    ? { name: AppRoute.PLACE, params: { type: target.type, id: target.id }, query }
    : {
        name: AppRoute.PLACE_PROVIDER,
        params: { provider: 'transitland', placeId: target.stopKey },
        query,
      }
}

/** Whether the tap was on a stop that opens a place. */
function openStop(e: any): boolean {
  const target = targetAt(e)
  if (!target || !activeStrategy) return false
  return activeStrategy.dispatchPoiClick(e, () => router.push(target as any))
}

function refAt(e: any): PortolanRouteRef | null {
  const f = e.features?.[0]
  return routeRefFor(f?.properties, f?.geometry?.coordinates)
}

async function openRoute(ref: PortolanRouteRef) {
  const target = await resolveRouteRef(ref)
  // No feed claims this id here — the pyramid draws a line barrelman has
  // no timetable for. Nothing to open, and nothing to say about it.
  if (!target) return
  router.push({
    name: AppRoute.TRANSIT_ROUTE,
    params: { feedId: target.feedId, routeId: target.routeId },
  })
}

function bindListeners() {
  if (!map || listenersBound) return
  listenersBound = true
  // marker dots, bundle pills and route bullets are canvas-drawn the
  // first time a layer asks for them — any feed's colors and labels
  // work with no sprite sheet
  const m = map
  removeImageDrawer = addImageDrawer(m, id => {
    const image = drawPortolanImage(id)
    if (image) m.addImage(id, image, { pixelRatio: 2 })
  })
  boundHandlers = {
    // symbols re-materialize as tiles come and go; the hydrator dedupes
    moveend: () => {
      requestSync()
      requestHydrate()
    },
    // moveend fires while tiles are still arriving; idle is the settled
    // signal, and without it a sweep that found nothing mid-flight was
    // never retried. It is also when the glyphs for the labels just drawn
    // have certainly arrived, which is what an exact wrap count needs.
    idle: () => {
      requestHydrate()
      remeasureRows()
    },
    // A Mapbox theme switch is a config change on the basemap import: no
    // style.load, no rebuild, nothing that would otherwise re-letter our
    // names. styledata is where that change surfaces. Only a FLIP of the
    // verdict repaints, and on this engine the verdict is one property
    // read — MapLibre swaps the whole style, so it never needs this.
    styledata: () => {
      if (engine !== MapEngine.MAPBOX) return
      const dark = basemapLabelPaint()['text-color'] === LABEL_TEXT_DARK_MAP
      if (dark !== inkDark) refreshLabelPaint()
    },
    sourcedata: (e: any) => {
      if (
        typeof e.sourceId === 'string' &&
        e.sourceId.startsWith(TILE_SOURCE_PREFIX) &&
        e.isSourceLoaded
      ) {
        requestHydrate()
      }
    },
  }
  for (const [ev, fn] of Object.entries(boundHandlers)) map.on(ev, fn)

  // Stop clicks → the same place detail every other click on the map
  // opens. Per-layer delegates internally re-check getLayer() on every
  // event, so like setupPoiHandlers they survive setStyle: bound once per
  // map, they go dormant while the layers are absent and wake when they
  // re-appear. Which place a feature identifies is decided in
  // lib/transit/portolan/class-groups (pure, tested); this only turns it into a route.
  const onStopEnter = (e: any) => {
    if (
      targetAt(e)
      && mapPoiClickPolicy.enabled
      && !useMapToolsStore().rawClickCapture
    ) {
      map.getCanvas().style.cursor = 'pointer'
    }
  }
  const onLeave = () => {
    if (map && !useMapToolsStore().rawClickCapture) {
      map.getCanvas().style.cursor = ''
    }
  }
  const onStopClick = (e: any) => {
    if (!useMapToolsStore().rawClickCapture) openStop(e)
  }
  // Route clicks → the line's own detail, the way tapping a bullet in a
  // station header opens it. The pair that page is keyed by has to be
  // resolved first (portolan-routes), so a hover warms the answer and the
  // tap that follows navigates with nothing in front of it.

  /** Whether a stop that would open a place sits under this same point. */
  const stopUnder = (e: any) => {
    const layers = STOP_CLICK_LAYERS.filter(l => map.getLayer(l))
    if (!layers.length) return false
    return map
      .queryRenderedFeatures(e.point, { layers })
      .some((f: any) => stopTargetFor(f.properties))
  }

  const onRouteEnter = (e: any) => {
    const ref = refAt(e)
    if (!ref) return
    map.getCanvas().style.cursor = 'pointer'
    void resolveRouteRef(ref)
  }
  const onRouteClick = async (e: any) => {
    const ref = refAt(e)
    if (!ref) return
    // A station's symbols are drawn above the bullets, and both layers get
    // the click when they overlap. The one on top is the one being
    // pointed at, so a bullet lying under a stop label yields to it —
    // otherwise the two handlers would both navigate, ours last.
    if (stopUnder(e)) return
    await openRoute(ref)
  }

  boundLayerHandlers = [
    ...STOP_CLICK_LAYERS.flatMap(layer => [
      { event: 'mouseenter', layer, fn: onStopEnter },
      { event: 'mouseleave', layer, fn: onLeave },
      { event: 'click', layer, fn: onStopClick },
    ]),
    ...ROUTE_CLICK_LAYERS.flatMap(layer => [
      { event: 'mouseenter', layer, fn: onRouteEnter },
      { event: 'mouseleave', layer, fn: onLeave },
      { event: 'click', layer, fn: onRouteClick },
    ]),
  ]
  for (const { event, layer, fn } of boundLayerHandlers) map.on(event, layer, fn)
  stopConnectivityWatch = watch(isOffline, () => requestSync())
}

function unbindListeners() {
  if (!map || !listenersBound) return
  listenersBound = false
  for (const [ev, fn] of Object.entries(boundHandlers)) map.off(ev, fn)
  boundHandlers = {}
  for (const { event, layer, fn } of boundLayerHandlers) map.off(event, layer, fn)
  boundLayerHandlers = []
  stopConnectivityWatch?.()
  stopConnectivityWatch = null
  removeImageDrawer?.()
  removeImageDrawer = null
  if (hydrateQueued) {
    cancelAnimationFrame(hydrateQueued)
    hydrateQueued = 0
  }
}

/** The feed list, probed once per session. A missing index (portolan not
 *  yet deployed on this barrelman, or barrelman not configured) resolves
 *  to [] and the feature is silently absent. */

/** One feed's manifest, fetched the first time that feed is mounted.
 *  Fetching all of them up front cost ~90 requests before a single
 *  ribbon could be drawn. */
function ensureFeedStyle(feed: string): Promise<void> {
  const pending = stylePending.get(feed)
  if (pending) return pending
  if (feedStyles.has(feed)) return Promise.resolve()
  const p = fetch(`${proxyBase()}/${encodeURIComponent(feed)}/style.json`)
    .then(res => (res.ok ? res.json() : null))
    .catch(() => null)
    .then(s => {
      feedStyles.set(feed, s)
      stylePending.delete(feed)
    })
  stylePending.set(feed, p)
  return p
}

/**
 * Fetch feeds' manifests before they are mounted, for a caller that knows
 * where the map is going (the embed's preload). They are `no-cache` on the
 * wire, so warming the HTTP cache would not save the trip; this keeps them
 * where `mountFeed` reads them.
 */
export function prefetchFeedStyles(feeds: string[]): Promise<void> {
  return Promise.all(feeds.map(ensureFeedStyle)).then(() => undefined)
}

const styleForFeed = (feed: string) => feedStyles.get(feed) ?? null

/** In-flight per-feed manifest fetches, so a burst of reconciles asks once. */
const stylePending = new Map<string, Promise<void>>()

/** Feeds currently mounted on the map: source + its band layers. */
const mounted = new Set<string>()

/** Junction ramp layers, bottom-most first. Steady ribbons insert below them,
 *  so a ramp draws over the steady ink it crosses, whichever feed it is. */
const rampLayers = new Set<string>()

function lowestRamp(ghost: boolean): string | undefined {
  for (const id of rampLayers) {
    const layer = ghost ? ghostId(id) : id
    if (map.getLayer(layer)) return layer
  }
}

/**
 * The basemap's first label layer. Ribbons go UNDER it: a route drawn over
 * the street names and shop names it passes is ink on top of the map
 * rather than part of it, and the label is the thing a reader needs.
 *
 * `after` names a layer the anchor has to clear — see `firstLabelLayerId`.
 */
function firstLabelLayer(after?: string): string | undefined {
  return firstLabelLayerId(map ? styleLayers() : [], after)
}

/**
 * The basemap's extruded buildings, when it has them. The solid ribbon
 * goes under them so a building occludes the line it passes behind, and a
 * dimmed GHOST copy goes over them so the route still reads through the
 * block instead of disappearing into it.
 */
function buildingLayer(): string | undefined {
  const id = layerGroups.building3d
  return map?.getLayer?.(id) ? id : undefined
}

/**
 * MapLibre validates every added layer and source against a serialization of
 * the whole style, so a feed's few hundred generated layers cost O(n²). They
 * are built here, not authored, and skip it.
 */
function addLayer(spec: any, before?: string) {
  if (engine !== MapEngine.MAPLIBRE || !map.style?.addLayer) return map.addLayer(spec, before)
  map.style.addLayer(spec, before, { validate: false })
  map._update(true)
  if (spec.type !== 'symbol') queueRouteBandLift()
}

let liftQueued = false

/** Ribbons mount as tiles hydrate, after a trip's line may already be up; lift it back over them. */
function queueRouteBandLift() {
  if (liftQueued) return
  liftQueued = true
  queueMicrotask(() => {
    liftQueued = false
    const lift = map && routeBandLift(styleLayers())
    if (!lift) return
    for (const id of lift.ids) map.moveLayer(id, lift.before)
  })
}

function addSource(id: string, spec: any) {
  if (engine !== MapEngine.MAPLIBRE || !map.style?.addSource) return map.addSource(id, spec)
  map.style.addSource(id, spec, { validate: false })
  map._update(true)
}

/** The style's layers in draw order, without serializing the style. */
function styleLayers(m: any = map): any[] {
  if (typeof m?.getLayersOrder !== 'function') return m?.getStyle?.()?.layers ?? []
  return m.getLayersOrder().map((id: string) => m.getLayer(id)).filter(Boolean)
}

/**
 * Can this style take layers yet? Parsed, not fully fetched: that is all
 * addLayer and the label/building anchors need, and isStyleLoaded() is
 * false while any one pyramid has a tile in flight (see hydrationReady).
 * serialize() throws before the stylesheet is read, hence the catch.
 */
function styleReady(m: any): boolean {
  try {
    return styleLayers(m).length > 0
  } catch {
    return false
  }
}

/** The one deferred re-run sync() schedules while the style is unusable. */
let resyncTimer: ReturnType<typeof setTimeout> | null = null
const RESYNC_MS = 250
const RESYNC_TRIES = 40

/** Re-run sync() once the style can take layers. Polls rather than waiting
 *  on 'idle', which a map that has already settled never fires again;
 *  moveend and style.load are the long-stop once the tries run out. */
function scheduleResync(m: any) {
  if (resyncTimer) return
  let tries = 0
  const tick = () => {
    resyncTimer = null
    if (map !== m) return
    if (styleReady(m)) return void sync()
    if (++tries > RESYNC_TRIES) return
    resyncTimer = setTimeout(tick, RESYNC_MS)
  }
  resyncTimer = setTimeout(tick, RESYNC_MS)
}

function cancelResync() {
  if (resyncTimer) clearTimeout(resyncTimer)
  resyncTimer = null
}

async function sync() {
  const m = map
  if (!m) return
  const [regions, merged] = await Promise.all([ensureRegions(), drawableMerged()])
  if (!regions.length || map !== m) return
  // Those awaits outlast the style on a cold cache — ~90 requests before the
  // first ribbon — and a first paint has no style.load left to wait for.
  if (!styleReady(m)) {
    scheduleResync(m)
    return
  }
  const built = addSourcesAndLayers(regions)
  const mergedChanged = reconcileMerged(merged)
  const mountedAny = await reconcileFeeds(perFeedRegions(regions, merged))
  if (map !== m) return
  // Runs on every moveend; the re-applies are for what was just added, and
  // each costs a setData or a style edit, so a pan that added nothing skips them.
  if (built) {
    refreshLabelPaint()
    applyStations()
  }
  remeasureRows()
  if (built || mountedAny || mergedChanged) {
    applyTileFilters()
    applyRibbonDim()
  }
  requestHydrate()
}

/**
 * Add one ribbon layer, placed under the basemap's buildings so a route
 * that passes behind a tower is occluded by it rather than floating over
 * the city.
 *
 * How the occluded part stays faintly visible depends on the engine.
 * Mapbox has `line-occlusion-opacity`, which is depth-aware and costs one
 * layer: the hidden run of the line is drawn at that opacity and the rest
 * is untouched. MapLibre has no equivalent, so there it takes two layers
 * — the solid line below the buildings and a dimmed twin above them —
 * which approximates the same reading, at the price of the ghost showing
 * through everywhere rather than only where something stands in the way.
 */
function addRibbonLayer({ spec, opacity, ramp }: RibbonLayer) {
  const labels = firstLabelLayer()
  const buildings = buildingLayer()
  const remember = (id: string, ghost: boolean) => {
    structuralFilter.set(id, spec.filter)
    ribbonPaint.set(id, {
      color: spec.paint['line-color'],
      opacity,
      width: spec.paint['line-width'],
      offset: spec.paint['line-offset'],
      ghost,
    })
  }
  remember(spec.id, false)

  if (engine === MapEngine.MAPBOX) {
    addLayer(ribbonVariant(spec, isolationOpacity(opacity, false, isolationView()), 'mapbox'))
    if (ramp) rampLayers.add(spec.id)
    return
  }

  addLayer(
    ribbonVariant(spec, isolationOpacity(opacity, false, isolationView()), 'solid'),
    (!ramp && lowestRamp(false)) || buildings || labels,
  )
  if (ramp) rampLayers.add(spec.id)
  if (!buildings) return
  remember(ghostId(spec.id), true)
  addLayer(
    ribbonVariant(spec, isolationOpacity(opacity, true, isolationView()), 'ghost'),
    (!ramp && lowestRamp(true)) || firstLabelLayer(buildings),
  )
}

/** Mount the feeds the viewport wants; true when any was newly mounted. */
async function reconcileFeeds(regions: PortolanIndexEntry[]): Promise<boolean> {
  if (!map?.getSource(SRC_STATIONS)) return false
  const b = map.getBounds()
  const { want, drop } = planMounts(
    regions,
    { w: b.getWest(), s: b.getSouth(), e: b.getEast(), n: b.getNorth() },
    new Set([...mounted].filter(feed => !isMergedTier(feed))),
  )
  for (const feed of drop) unmountFeed(feed)

  // A feed's own manifest carries its class widths; fetch it before the
  // layers read it, but only for the handful actually being mounted.
  const fresh = want.filter(r => !mounted.has(r.feed))
  if (fresh.length) {
    const m = map
    await Promise.all(fresh.map(r => ensureFeedStyle(r.feed)))
    if (map !== m) return false
  }
  for (const r of want) mountFeed(r)
  return fresh.length > 0
}

// ── sources + layers (MapView.vue:985-1286 addLayers, 1442-1499 clones) ─

function addSourcesAndLayers(regions: PortolanIndexEntry[]): boolean {
  if (map.getSource(SRC_STATIONS)) return false // this style is already built
  // setStyle({diff:false}) (a theme or basemap swap) removes every layer we
  // added while the map object stays, so the mounted set must be cleared too.
  clearMounts()
  structuralFilter.clear()
  ribbonPaint.clear()

  addSource(SRC_STATIONS, { type: 'geojson', data: EMPTY_FC })
  addSymbolLayers()
  // the style swap took a drawn route's line with it
  if (drawnRoutes) {
    syncDrawnLines()
    applyStations()
  }
  // Freshly mounted layers know nothing of a dim or a hide already in force.
  if (networkDimmed) applyStationDim()
  if (networkHidden) applyNetworkVisibility()
  return true
}

/**
 * Put ONE feed's pyramid on the map: its vector source and the ribbon layers
 * that read it. The viewport decides which feeds mount, as it does for tiles.
 */
function mountFeed(r: PortolanIndexEntry) {
  mountPyramid({
    feed: r.feed,
    tiles: `${proxyBase()}/${encodeURIComponent(r.feed)}/{z}/{x}/{y}.mvt`,
    maxzoom: r.maxzoom ?? 15,
    bounds: r.bounds,
    style: styleForFeed(r.feed),
  })
}

interface Pyramid {
  feed: string
  tiles: string
  maxzoom: number
  bounds?: number[]
  style: PortolanStyleSet | null
}

function mountPyramid(p: Pyramid) {
  if (mounted.has(p.feed) || !map?.getSource(SRC_STATIONS)) return
  if (map.getSource(srcTiles(p.feed))) return
  mounted.add(p.feed)

  const src = srcTiles(p.feed)
  addSource(src, {
    type: 'vector',
    tiles: [withElevationFormat(p.tiles)],
    minzoom: 0,
    maxzoom: p.maxzoom, // the renderer overzooms above the pyramid top
    ...(p.bounds?.length === 4 ? { bounds: p.bounds } : {}),
  })
  for (const layer of feedRibbonLayers(p.feed, modeExprs(p.style), forkOffsets, basemapFerryPaint())) addRibbonLayer(layer)
}

/** Each merged tier's source spec as last mounted; a change remounts it. */
const mergedMountKeys = new Map<string, string>()

/**
 * The merged tiers the map can draw. Offline, only a saved region can supply
 * a tier's tiles; without one, the per-feed pyramids older regions saved are
 * what can still draw its feeds.
 */
async function drawableMerged(): Promise<PortolanMerged[]> {
  const tiers = await ensureMerged()
  if (!isOffline.value) return tiers
  const saved = await Promise.all(tiers.map(t => isMergedSaved(t.tier)))
  return tiers.filter((_, i) => saved[i])
}

/** Mount or drop each merged tier; true when the map changed. */
function reconcileMerged(tiers: PortolanMerged[]): boolean {
  if (!map?.getSource(SRC_STATIONS)) return false
  let changed = false
  for (const tier of MERGED_TIERS) {
    const merged = tiers.find(t => t.tier === tier)
    const key = merged ? `${merged.version ?? ''}|${merged.maxzoom}` : ''
    const on = mounted.has(tier)
    if (on && key === mergedMountKeys.get(tier)) continue
    if (on) unmountFeed(tier)
    mergedMountKeys.set(tier, key)
    changed ||= on || !!merged
    if (!merged) continue
    feedStyles.set(tier, merged.style)
    mountPyramid({
      feed: tier,
      tiles: mergedTileTemplate(proxyBase(), tier, merged.version),
      maxzoom: merged.maxzoom,
      bounds: merged.bounds,
      style: merged.style,
    })
  }
  return changed
}

function basemapFerryPaint(): FerryPaint {
  const id = BASEMAP_FERRY_LAYERS.find((l) => map.getLayer(l))
  if (!id) return FERRY_LINE
  return {
    color: map.getPaintProperty(id, 'line-color') ?? FERRY_LINE.color,
    width: map.getPaintProperty(id, 'line-width') ?? FERRY_LINE.width,
    dasharray: map.getPaintProperty(id, 'line-dasharray') ?? FERRY_LINE.dasharray,
    // the basemap fades its lanes in by zoom; ribbons only draw from the
    // ferry band up, where that fade has finished
    opacity: FERRY_LINE.opacity as unknown as Expr,
  }
}

/** Take a feed back off the map — its layers first, then its source. */
function unmountFeed(feed: string) {
  if (!mounted.has(feed)) return
  mounted.delete(feed)
  if (!map?.style) return
  for (const l of styleLayers()) {
    const id: string = l.id
    if (l.source === srcTiles(feed) || id.endsWith(`-${feed}`) || id.startsWith(`${srcTiles(feed)}-`)) {
      if (map.getLayer(id)) map.removeLayer(id)
      structuralFilter.delete(id)
      ribbonPaint.delete(id)
      rampLayers.delete(id)
    }
  }
  if (map.getSource(srcTiles(feed))) map.removeSource(srcTiles(feed))
}

/**
 * Re-letter the existing labels for whatever the basemap is painting now.
 *
 * Rebuilding the layers already picks up the current paint, but that only
 * happens when the style is replaced. This runs on every sweep, so a
 * theme change tracks even if the layers outlive it — the station names
 * follow the street names, which is what the style does for its own.
 */
function refreshLabelPaint() {
  if (!hydrationReady()) return
  const paint = basemapLabelPaint()
  inkDark = paint['text-color'] === LABEL_TEXT_DARK_MAP
  for (const id of ['portolan-station-labels', 'portolan-station-labels-hi']) {
    if (!map.getLayer(id)) continue
    map.setPaintProperty(id, 'text-color', paint['text-color'])
    map.setPaintProperty(id, 'text-halo-color', paint['text-halo-color'])
    map.setPaintProperty(id, 'text-halo-width', paint['text-halo-width'])
  }
  // a caterpillar keeps the line's own colour; only its halo follows
  for (const id of ['portolan-cats', 'portolan-cat-text']) {
    if (!map.getLayer(id)) continue
    map.setPaintProperty(id, 'text-halo-color', paint['text-halo-color'])
  }
}

/** How to letter a station name over whatever the basemap is painting.
 *  The logic is pure and lives in lib/transit/portolan/expressions, where it is
 *  tested against the real styles in both themes — this got shipped
 *  wrong twice while it was guesswork spread across two files. */
let labelPaintMemo: { style: any; dark: boolean; mapboxDark: boolean | undefined; paint: any } | null = null
function basemapLabelPaint() {
  const style = map?.style
  const mapboxDark = mapboxIsDark()
  const memo = labelPaintMemo
  if (memo && style && memo.style === style && memo.dark === themeDark && memo.mapboxDark === mapboxDark) {
    return memo.paint
  }
  const paint = labelPaintFor(map?.getStyle?.()?.layers ?? [], themeDark, mapboxDark)
  labelPaintMemo = { style, dark: themeDark, mapboxDark, paint }
  return paint
}

/**
 * Mapbox Standard's own answer about its theme, or undefined on any style
 * that has no answer to give.
 *
 * Standard keeps its basemap in an IMPORT. None of the layers that letter
 * the streets are in `getStyle().layers`, and there is no background layer
 * either — inspecting the style from outside sees a map with no basemap in
 * it at all, and the only text-colours on offer belong to parchment's own
 * overlays. That is why the names stayed black through a theme switch on
 * this engine while MapLibre's followed: MapLibre rebuilds the whole style
 * (so the layers came back re-lettered), and Mapbox just reconfigures the
 * import in place, leaving nothing for a reader to notice.
 *
 * `lightPreset` is what the theme switch actually sets — see
 * mapbox-strategy's setMapTheme — and it is the same dial Standard's own
 * street labels change colour on. Reading it is not inference.
 */
function mapboxIsDark(): boolean | undefined {
  if (engine !== MapEngine.MAPBOX || !map) return undefined
  try {
    // satellite and hybrid import no basemap fragment; asking them for a
    // config property throws
    const fragments = (map.style as any)?.fragments
    if (!fragments?.some?.((f: any) => f.id === 'basemap')) return undefined
    const preset = (map as any).getConfigProperty?.('basemap', 'lightPreset')
    return darkFromLightPreset(preset) ?? undefined
  } catch {
    return undefined
  }
}

/**
 * How to count the rows a station name wraps to, best available first.
 *
 * The bullet strip hangs below the last row, so this number IS the strip's
 * position — an error of one row is either a strip drawn across the name
 * or a strip floating a line clear of it, which is the gap and the overlap
 * both. The renderer's own glyph advances answer it exactly; a canvas
 * measuring a substituted face only approximates it, and the 12% slack
 * that approximation carries buys one failure to avoid the other.
 *
 * `key` names the measurement so a pass made before the glyphs arrived can
 * be redone once they have.
 */
function rowMeasurer(): { key: string; rows: (name: string) => number } {
  const font = basemapLabelFont()
  const css = cssFontFor(font)
  const exact = glyphAdvances(map, font)
  if (!exact) return { key: `canvas:${css}`, rows: name => estRows(name, css) }
  return {
    key: `glyphs:${exact.key}`,
    // a name reaching outside the ranges loaded so far still gets an
    // answer, just not this one
    rows: name => estRowsFromAdvances(name, exact.of) ?? estRows(name, css),
  }
}

/**
 * Re-count the wraps once a better measurement is available.
 *
 * prepareStations runs the moment the symbols land, which is before the
 * engine has fetched the glyphs for a single one of them — so the first
 * count is always the canvas estimate. By the time the map goes idle the
 * glyphs for everything on screen are loaded, and the exact count can
 * replace it. Cheap when nothing changed: same key, no work; same counts,
 * no setData.
 */
function remeasureRows() {
  if (!stationsRaw?.features) return
  const measurer = rowMeasurer()
  if (measurer.key === rowsKey) return
  rowsKey = measurer.key
  let moved = 0
  for (const f of stationsRaw.features) {
    const p = f.properties
    if (!labelsItsOwnName(p)) continue
    const rows = measurer.rows(String(p.name ?? ''))
    if (rows === p.nrows) continue
    p.nrows = rows
    moved++
  }
  if (moved) applyStations()
}

/** The station-name face for whatever basemap is loaded; see `labelFontFor`. */
function basemapLabelFont(): string[] {
  const symbols = styleLayers()
    .filter(l => l?.type === 'symbol')
    .map(l => ({ id: l.id, type: l.type, layout: { 'text-font': map.getLayoutProperty(l.id, 'text-font') } }))
  return labelFontFor(symbols, LABEL_FONT)
}

/** Symbols render from the hydrated stations source, never straight from the tiles. */
function addSymbolLayers() {
  const layers = symbolLayers({
    source: SRC_STATIONS,
    mapbox: engine === MapEngine.MAPBOX,
    anchorOffsets: forkOffsets,
    labelFont: basemapLabelFont(),
    labelPaint: basemapLabelPaint(),
  })
  for (const layer of layers) addLayer(layer)
  // a style rebuild mid-isolation must come up already relaxed
  applyStationZoomRelax()
  applyStationScale()
}

function removeAll() {
  if (!map?.getStyle()) return
  for (const layer of map.getStyle().layers ?? []) {
    if (layer.id.startsWith('portolan-')) map.removeLayer(layer.id)
  }
  for (const src of Object.keys(map.getStyle().sources ?? {})) {
    if (src.startsWith('portolan-')) map.removeSource(src)
  }
}

// Ribbons gate on the GPU: the acts bit test and the scalar mode ride as
// layer filters combined with each layer's structural filter. What the
// GPU cannot do is re-center a thinned bundle, so surviving ribbons keep
// their union offsets — the honest trade for controls that work without
// the whole document. Symbols are gated in applyStations instead; these
// filters must NEVER touch a symbol layer or symbols gate twice.

/**
 * The instant an isolated route is drawn for.
 *
 * The slider wins when the rider has moved it — they are asking about
 * that hour — and otherwise it is now, because "show me this line" means
 * the line as it runs. Only isolation defaults to a time: the network
 * view with no slider set draws every hour's railway at once, which is
 * the right answer for a map of a system.
 */
function isolationTime(): Date {
  return serviceTime ?? new Date()
}

function applyTileFilters() {
  // Same reason hydration cannot wait on isStyleLoaded(): with a source
  // per pyramid the style is almost never "loaded", and a class toggle
  // or a nudge of the time slider would quietly do nothing.
  if (!hydrationReady()) return
  const clauses: Expr[] = []
  // Isolation deliberately does NOT narrow this: the network stays drawn
  // and steps back in applyRibbonDim instead.
  const acts = actsFilterExpr(serviceTime)
  if (acts) clauses.push(acts)
  const cls = classFilterExpr(classesOff)
  if (cls) clauses.push(cls)
  for (const [id, structural] of structuralFilter) {
    if (!map.getLayer(id)) continue
    map.setFilter(id, composeFilter(structural, clauses), { validate: false })
  }
}

function isolationView(): IsolationView {
  return {
    route: isolatedRoute,
    overridden: !!isolatedGeometry,
    networkDimmed,
    dim: isolationDim(),
    at: isolationTime(),
  }
}

/** Re-derive every ribbon's opacity, width and offset from the paint it was
 *  built with. */
function applyRibbonDim() {
  if (!hydrationReady()) return
  const view = isolationView()
  for (const [id, p] of ribbonPaint) {
    if (!map.getLayer(id)) continue
    if (p.width !== undefined) {
      map.setPaintProperty(id, 'line-width', isolationWidth(p.width, view))
    }
    if (p.offset !== undefined) {
      map.setPaintProperty(id, 'line-offset', isolationOffset(p.offset, view))
    }
    const o = isolationOpacity(p.opacity, p.ghost, view)
    if (engine === MapEngine.MAPBOX) {
      // Mapbox keeps the alpha in the colour so line-opacity can stay
      // constant for line-occlusion-opacity (see addRibbonLayer).
      map.setPaintProperty(id, 'line-color', ribbonColorWithAlpha(p.color, o))
    } else {
      map.setPaintProperty(id, 'line-opacity', o)
    }
  }
}

/**
 * The network dim, applied to the stations, bullets and labels.
 *
 * The ribbons carry theirs inside an opacity expression; the symbol layers
 * have no such expression to fold into, so their opacity is set flat. They
 * are enumerated off the style for the same reason the dim targets are:
 * the set is per-feed and per-band, never fixed.
 */
function applyStationDim() {
  if (!map) return
  const o = networkDimmed && !stopsNarrowed() ? isolationDim() : 1
  let layers: any[] = []
  try {
    layers = styleLayers()
  } catch {
    return // style not ready — the mount path re-applies
  }
  for (const layer of layers) {
    if (!layer.id.startsWith('portolan-') || layer.type !== 'symbol') continue
    try {
      map.setPaintProperty(layer.id, 'icon-opacity', o)
      map.setPaintProperty(layer.id, 'text-opacity', o)
    } catch {
      // layer went away mid-sweep
    }
  }
}

function tileSourceIds(): string[] {
  // The live source registry where the engine exposes one: getStyle() would
  // serialize every layer just to list the source ids.
  const registry = map?.style?.tileManagers ?? map?.style?.sourceCaches
  const ids = registry ? Object.keys(registry) : Object.keys(map?.getStyle?.()?.sources ?? {})
  return ids.filter(s => s.startsWith(TILE_SOURCE_PREFIX))
}

/**
 * A sweep needs only our own sources installed, not `isStyleLoaded()`, which is
 * false while any source in the whole style is still fetching.
 */
function hydrationReady(): boolean {
  return !!map?.style && !!map.getSource(SRC_STATIONS)
}

/** Coalesce viewport reconciles: a drag ends in one moveend, but a
 *  zoom animation can end in several, and each would otherwise walk the
 *  index. */
let syncQueued = 0
function requestSync() {
  if (!map || syncQueued) return
  syncQueued = window.setTimeout(() => {
    syncQueued = 0
    void sync()
  }, 150)
}

function requestHydrate() {
  if (!map || hydrateQueued) return
  hydrateQueued = requestAnimationFrame(() => {
    hydrateQueued = 0
    // Mid-gesture, tiles land one sourcedata at a time and each sweep walks
    // querySourceFeatures across every mounted source. moveend re-requests,
    // so waiting the gesture out loses nothing.
    if (map.isMoving?.()) return
    hydrateSymbols()
  })
}

/** ONE hydration for every tiled symbol kind. Symbols cannot render
 *  straight off the vector source: cats carry vec/veclo anchor offsets
 *  as JSON text (MVT values are scalar), and stations/markers need the
 *  client-computed icon ids, bullet strips (brow) and wrap counts
 *  (nrows). Re-run as tiles come and go; the tiler writes each symbol
 *  into one owning tile per zoom, so the only duplicates to fold are
 *  across cached zoom levels. */
function hydrateSymbols() {
  if (!hydrationReady()) return
  const tiles = loadedTiles()
  if (stationsRaw && tiles !== null && tiles === hydratedTiles) return
  hydratedTiles = tiles
  const seen = new Set<string>()
  const feats: any[] = []
  for (const sid of tileSourceIds()) {
    if (!map.getSource(sid)) continue
    for (const sl of forkOffsets
      ? ['stations', 'markers', 'cat']
      : ['stations', 'markers']) {
      for (const f of map.querySourceFeatures(sid, { sourceLayer: sl })) {
        const p = { ...f.properties }
        p._feed = featureFeed(p, feedOfSource(sid))
        // Cats: the anchor is part of the identity — a route repeats the
        // same vec at every single-bullet chain along its line.
        // Stations/markers: name+routes at one coordinate IS the symbol.
        const key = symbolKey(sl, f, p)
        if (seen.has(key)) continue
        seen.add(key)
        // a bullet with no offset would sit on the centerline
        if (sl === 'cat' && !parseCatAnchors(p)) continue
        feats.push({ type: 'Feature', properties: p, geometry: f.geometry })
      }
    }
  }
  // Hydration runs on every idle, and setData makes the map render and go
  // idle again: an unchanged sweep has to stop here or the loop never ends.
  if (stationsRaw && sameKeys(seen, hydratedKeys)) return
  hydratedKeys = seen
  prepareStations({ type: 'FeatureCollection', features: feats })
}

/** Which tile data every feed source holds right now, or null where the
 *  engine does not say. A sweep reads nothing else, so an unchanged answer
 *  means an unchanged sweep. */
const tileData = new WeakMap<object, number>()
let tileDataSeq = 0
function loadedTiles(): string | null {
  const registry = map?.style?.tileManagers
  if (!registry) return null
  const parts: string[] = []
  for (const sid of tileSourceIds()) {
    const manager = registry[sid]
    if (typeof manager?.getRenderableIds !== 'function') return null
    for (const id of manager.getRenderableIds()) {
      const index = manager.getTileByID(id)?.latestFeatureIndex
      if (!index) continue
      if (!tileData.has(index)) tileData.set(index, ++tileDataSeq)
      parts.push(`${sid}/${id}/${tileData.get(index)}`)
    }
  }
  return parts.join(',')
}

function sameKeys(a: Set<string>, b: Set<string>): boolean {
  if (a.size !== b.size) return false
  for (const k of a) if (!b.has(k)) return false
  return true
}

/** Normalize the hydrated symbols and make them the live stations data —
 *  everything downstream (applyStations, time gating, class toggles,
 *  drawn icons) runs from here. */
function prepareStations(fc: any | null) {
  if (fc?.features) {
    const measurer = rowMeasurer()
    rowsKey = measurer.key
    for (const f of fc.features) prepareSymbol(f.properties, measurer.rows)
  }
  stationsRaw = fc
  applyStations()
}

function applyStations() {
  const src = map?.getSource?.(SRC_STATIONS)
  if (!src) return
  // A drawn route's stops ride along with whatever the tiles contribute.
  const drawn = drawnRoutes ? drawnStationFeatures(drawnRoutes, rowMeasurer().rows) : []
  const shown = stationsRaw
    ? shownSymbols(stationsRaw.features, {
        isolatedRoute,
        isolatedStops,
        tripLegs,
        drawn: drawn.length > 0,
        serviceTime,
        classesOff,
        stopService,
        now: new Date(),
      })
    : []
  src.setData({ type: 'FeatureCollection', features: drawn.length ? shown.concat(drawn) : shown })
}
