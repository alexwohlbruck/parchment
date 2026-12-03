import { MOON_ATTRIBUTION } from '@/lib/map-globe/moon'
import { onRotationGestureSettled } from '@/lib/map/rotation-gesture'
import { CLOUDS_ATTRIBUTION } from '@/lib/map-globe/clouds'
import { attachPoiElevation } from '@/services/map/poi-elevation.service'
import { attachBridgeLabels } from '@/services/map/bridge-labels.service'
import { GlobeSky } from '@/lib/map-globe/globe-sky'
import { mapTime } from '@/services/map/map-time.service'
import { MILKY_WAY_ATTRIBUTION } from '@/lib/map-globe/celestial'
import { attachGolfPins } from '@/services/map/golf-pins.service'
import { attachIndoor } from '@/services/map/indoor.service'
import { attachCampusLabels } from '@/services/map/campus-labels.service'
import { attachChartPaper } from '@/services/map/chart-paper.service'
import { attachIndoorTerrain } from '@/services/map/indoor-terrain.service'
import { attachIndoorFlights } from '@/services/map/indoor-flights.service'
import { MapStrategy } from '@/services/map/providers/map.strategy'
import {
  Map as MaplibreMap,
  NavigationControl,
  GeolocateControl,
  AttributionControl,
  ScaleControl,
  LngLatBounds,
  LngLatLike,
  Marker,
  GeoJSONSource,
  LngLat as MaplibreLngLat,
  CameraOptions,
  setWorkerUrl,
  setWorkerCount,
  prewarm,
  addProtocol,
} from 'maplibre-gl'
import type { StyleSpecification } from 'maplibre-gl'
import 'maplibre-gl/dist/maplibre-gl.css'
// MapLibre 6 is ESM-only and loads its worker from a URL it computes at
// runtime, relative to its own `import.meta.url`. A bundler cannot see that as
// a worker reference, so the file is never emitted next to the bundle and the
// request comes back empty — the map then fails to start with "Loading Worker
// ... blocked because of a disallowed MIME type". Worse, when `import.meta.url`
// is not an http URL the library gives up and returns an empty string, which
// resolves against the page root and trips a file:// security error.
//
// `?url` makes Vite emit the worker as a real asset and hand back its final
// URL, in dev and in a production build alike, and `setWorkerUrl` is the
// library's supported way to say where it went.
import maplibreWorkerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url'

setWorkerUrl(maplibreWorkerUrl)
// MapLibre parses every source on one worker outside Safari. Two cut tile waits 3-5x; more delivered tiles faster than the
// main thread could take them and dropped frames mid-gesture.
setWorkerCount(2)
// Start the workers now, while the rest of the bundle is still evaluating,
// rather than when the map is made at the end of it. Each fetches the worker
// and then the chunk it imports, one after the other, and no tile can be laid
// out until both are in: left to the map, that was the first second after it
// appeared.
if (typeof Worker !== 'undefined') prewarm()

import {
  Basemap,
  MapTheme,
  MapStyleId,
  PoiStyleId,
  MapSettings,
  Layer,
  MapCamera,
  Pegman,
  MapillaryImage,
  MapProjection,
  LngLat,
  Waypoint,
  LayerType,
  ShadowMode,
} from '@/types/map.types'

import { Directions } from '@/types/directions.types'
import { decodeShape } from '@/lib/utils'
import { palette } from '@/lib/palette'
import { mapEventBus } from '@/lib/event-bus'
import { mapPoiClickPolicy } from '@/lib/map/map-poi-interaction'
import { mapboxLayerToMaplibreLayer } from '@/lib/map/mapbox-style-compat'
import { parsePlanetilerOsmId } from '@/lib/map/osm-feature-id'
import { useMapStore } from '@/stores/map.store'
import { useMapToolsStore } from '@/stores/map-tools.store'
import { createPegmanLayers, updatePegmanData } from '@/lib/street-view/pegman'
import { MapLayerGroup, TripGroup } from '@/services/map/providers/layer-group'
import { GUIDANCE_ROUTE_SOURCE } from '@/services/guidance/guidance-route-layer'
import { Component, watch } from 'vue'
import { createVueMarkerElement } from '@/lib/map/vue-marker'
import WaypointMarker from '@/components/map/markers/WaypointMarker.vue'
import InstructionPointMarker from '@/components/map/markers/InstructionPointMarker.vue'
import { useThemeStore } from '@/stores/theme.store'
import { useCategoryPaletteStore } from '@/stores/category-palette.store'
import { usePowerStore } from '@/stores/power.store'
import { mapRenderBudget, type MapRenderBudget } from '@/lib/power/power-saver'
import { createFrameCap } from '@/lib/map/frame-cap'
import {
  buildMapStyle,
  buildRoadsOnlyStyle,
  buildSatelliteStyle,
  layerGroups,
  maplibreProjection,
  MAX_PITCH,
  BUILDING_HEIGHT_EXPRESSION,
  BUILDING_BASE_EXPRESSION,
  BUILDING_ROOF_EDGE_LAYER,
} from '@/lib/map-style'
import { imageryStyle, isImageryStyleId, photorealisticSource, type ImagerySource } from '@/lib/imagery/imagery-stack'
import type { PhotorealisticLayer } from '@/lib/imagery/photorealistic-layer'
import { apiFetchAuth } from '@/lib/api'
import { isTransitPoi } from '@/lib/map-style/transit-poi.mjs'
import { combineFilters } from '@/lib/map-style/combine-filters'
import { registerPoiBadges, type BadgeHost } from '@/lib/map-style/poi-badge'
import { ISOLATED_COLLISION_LAYERS } from '@/lib/map-style/poi-dots'
import {
  probeBarrelmanBuildings,
  barrelmanBuildingsReady,
  barrelmanBuildingsTiles,
  recallBarrelmanBuildings,
  rememberBarrelmanBuildings,
} from '@/lib/map-style/barrelman-buildings'
import {
  OBJECT_FLAT_LAYERS,
  GOLF_PIN_LAYER,
  golfPinOpacity,
  golfFlagStanding,
  TREE_OPACITY,
  DETAIL_TILES,
  BUILDING_3D_TILES,
  LANDMARK_SOURCE,
  LANDMARK_TILES,
  DETAIL_SOURCE,
  BRIDGE_DECK_TILES,
  TUNNEL_CUT_TILES,
  WOOD_LAYER,
  forestFloorColor,
} from '@/lib/map-style/detail-layers'
import type { GlbModel } from '@/lib/map-objects/glb.mjs'
import { loadModelPack } from '@/lib/map-objects/model-pack.mjs'
import { BakedBridgeLayer } from '@/lib/map-decks/baked/baked-bridge-layer'
import { deckPalette, withRouteColors } from '@/lib/map-decks/palette'
import type { RouteTrack } from '@/lib/map-decks/deck.types'
import { isFlatBridge } from '@/lib/map-decks/flat-bridges'
import { TunnelLayer } from '@/lib/map-tunnels/tunnel-layer'
import { TerrainCarver, cutCarving } from '@/lib/map-terrain/carver'
import { roofCuts } from '@/lib/map-decks/roofs'
import { bedsOf, bedTile } from '@/lib/map-decks/beds'
import { terrainSampler, type TerrainSampler } from '@/lib/map-decks/ground'
import { TERRAIN_TILES } from '@/lib/map-style/terrain'
import { isFlatTunnel, mutedTunnelOpacity } from '@/lib/map-tunnels/flat-tunnels'
import { ANCHOR_PROPERTY, ELEVATION_PROFILE, HEIGHT_PROPERTY, OCCLUSION_PROPERTY, PITCH_PROPERTY, PROFILE_PROPERTY, STATION_ANCHOR, STATION_HEIGHT, elevatesLine, holdsWidth, raisesSymbol, seesThrough } from '@/lib/map-elevation/elevated-lines'
import { buildTileUrl, withDeckPieces } from '@/lib/map-style/build'
import { INDOOR_LAYER_PREFIX } from '@/lib/map-style/indoor-layers'
import { showsBasement, type FloorRequest } from '@/lib/indoor/indoor-venue'
import { fadedPaint } from '@/lib/map-style/surface-fade'
import { layerChanges, styleChanges, type PropertyChange } from '@/lib/map-style/restyle'
import { raisedLayerId } from '@/lib/map-decks/bridge-labels'

/** How solid the 3D buildings, and the rest of the surface but the transit network, stay while a floor plan shows a basement under them. */
const BASEMENT_BUILDING_OPACITY = 0
const BASEMENT_SURFACE_OPACITY = 0.22

type PaintProperty = Parameters<MaplibreMap['setPaintProperty']>[1]
import { isOverlay, slotBeforeId } from '@/lib/map/layer-slots'
import {
  ObjectLayer,
  OBJECT_MODEL_PACK,
  OBJECT_SOLID,
  OBJECT_SPECS,
  DECIDUOUS,
  MIDSUMMER,
  dayOfYear,
  objectPalette,
  rampAt,
  seasonRamps,
  yearAt,
} from '@/lib/map-objects'
import { LandmarkLayer } from '@/lib/map-objects/landmark-layer'
import { GROUND_LAYERS, baseGroundColor, groundColor, type GroundLayer } from '@/lib/map-style/seasonal-ground'
import { themeEngraved, themeShading } from '@/lib/map-style/themes'
import { INSIDE_STATE, landmarkFlavor, REPLACEABLE_SOURCE_LAYERS, REPLACED_STATE, replaceablePaint, replacedIds } from '@/lib/map-objects/landmarks'
import { FURNITURE_OBJECTS } from '@/lib/map-objects/furniture'
import {
  terrainSource,
  TERRAIN_SOURCE_ID,
  TERRAIN_EXAGGERATION,
  TERRAIN_SHADING,
  FINE_TERRAIN_PROTOCOL,
} from '@/lib/map-style/terrain'
import { FineTerrain } from '@/lib/map-style/fine-terrain'
import { GLOBE_PROTOCOL } from '@/lib/map-style/globe-layers'
import { loadGlobeTile } from '@/lib/map-style/globe-tiles'

const fineTerrain = new FineTerrain()
addProtocol(FINE_TERRAIN_PROTOCOL, async params => ({ data: await fineTerrain.tile(params.url) }))
addProtocol(GLOBE_PROTOCOL, async (params, abort) => ({ data: await loadGlobeTile(params.url, abort.signal) }))
import {
  rgbToHex,
  adjustLightness,
} from '@/lib/utils'
import {
  createBuildingShade,
  liveBuildingShade,
  shadeLight,
  castShadow,
  removeBuildingShade,
  shadowCasters,
} from '@/lib/map/building-shade'
import { shadowStrength } from '@/lib/map/shadow-mode'
import { setFrameTaskBudget } from '@/lib/map/rendering/frame-task'
import { onViewSettled } from '@/lib/map/view-settled'
/** Milliseconds of each frame the map's background tasks share, at rest and while the camera moves. */
const RESTING_TASK_BUDGET = 4
const MOVING_TASK_BUDGET = 2

function getPrimaryThemeHex(): string {
  try {
    const span = document.createElement('span')
    span.style.position = 'absolute'
    span.style.left = '-9999px'
    span.className = 'text-primary'
    document.body.appendChild(span)
    const color = getComputedStyle(span).color
    document.body.removeChild(span)
    return rgbToHex(color)
  } catch {
    return '#04CB63'
  }
}

function buildStreetViewPaint(configuration: any) {
  const primary = getPrimaryThemeHex()
  const fill = adjustLightness(primary, 8)
  const stroke = adjustLightness(primary, -18)
  const paint: any = { ...(configuration?.paint || {}) }
  if (configuration.type === 'circle') {
    paint['circle-color'] = fill
    paint['circle-opacity'] = paint['circle-opacity'] ?? 0.85
    paint['circle-stroke-color'] = stroke
    paint['circle-stroke-width'] = paint['circle-stroke-width'] ?? 1.5
    paint['circle-stroke-opacity'] = paint['circle-stroke-opacity'] ?? 0.9
    paint['circle-emissive-strength'] = paint['circle-emissive-strength'] ?? 1
  }
  if (configuration.type === 'line') {
    paint['line-color'] = stroke
    paint['line-opacity'] = paint['line-opacity'] ?? 0.8
    paint['line-emissive-strength'] = paint['line-emissive-strength'] ?? 1
  }
  return paint
}

function applyThemedStreetViewStyling(layer: Layer): Layer {
  if (layer.type !== LayerType.STREET_VIEW) return layer
  const cloned: Layer = JSON.parse(JSON.stringify(layer))
  cloned.configuration.paint = buildStreetViewPaint(cloned.configuration)
  return cloned
}

/**
 * How close to flat still counts as top-down. Small enough that any pitch a
 * user can perceive falls outside it.
 */
const TOP_DOWN_EPSILON = 0.001

/** Narrow enough to be indistinguishable from a true orthographic camera. */
const ORTHO_FOV = 0.5

/**
 * The clip planes the plan view uses, as multiples of the camera's distance to
 * the map.
 *
 * MapLibre pins the near plane at `height / 50` whatever the field of view. In
 * a perspective view that is the right call — the camera sits about 1.5 screen
 * heights out and terrain can rise most of the way to it — but the ortho trick
 * throws the camera ~115 screen heights out, so the near plane ends up nearly
 * six thousand times closer than the far one and the depth buffer spends all
 * of its precision on empty air in front of the camera. What reaches the map
 * is a quantisation step tens of pixels deep: a tree's front and back land on
 * the same value and the crown shatters, and a roof and the wall below it
 * settle their argument by index order rather than by depth.
 *
 * Nothing is anywhere near the camera in a plan view — the whole scene sits in
 * a thin slab around the map plane — so the planes can close in around it. Half
 * the throw of headroom above and a full throw below is tens of kilometres of
 * clearance at any zoom a building or a mountain could use, and it takes the
 * far-to-near ratio from ~5800 to 4, which is finer than the perspective camera
 * ever gets.
 *
 * This is why the fix is not simply a wider ortho FOV: precision scales with
 * the square of the camera's distance, so buying it back that way costs the
 * flatness the plan view exists for — 5° would fix the depth and put visible
 * walls on every building at the edge of the screen.
 */
const ORTHO_NEAR = 0.5
const ORTHO_FAR = 2

/**
 * The zoom at which the globe has finished becoming a flat map.
 *
 * MapLibre's `globe` is shorthand for an interpolation — vertical perspective
 * at zoom 11, Mercator at 12 — rather than a sphere at every zoom. Past this
 * point a globe map and a Mercator map are the same map, and everything
 * written for the flat one applies again.
 */
const GLOBE_FLATTENS_AT = 12
/** Below this the sphere's edge can be on screen and it reads as a disc;
 *  above it the view is a flat map whatever the render path is doing.
 *  Matches where the Mapbox engine flattens outright. */
const SPHERE_READS_AS_OBJECT = 6

/** Degrees of pitch over which the plan-view roof outline fades out. */
const ROOF_EDGE_FADE_PITCH = 8

/** The one custom layer every 3D scene object is drawn by. */
const OBJECT_LAYER_ID = 'map-objects'

/** The custom layer drawing 3D landmarks; see `applyLandmarks`. */
const LANDMARK_LAYER_ID = 'map-landmarks'
/** The terrain carver's owner for the ground carved over decks that run under a roof. */
const ROOFED_DECKS = 'roofed-decks'
/** The terrain carver's owner for the ground levelled to each deck where it comes down to its road. */
const DECK_BEDS = 'deck-beds'

/** Longest the object models wait for the first tiles; see `firstTilesLaidOut`. */
const FIRST_TILES_WAIT_MS = 3000

/**
 * The first label layer the 3D objects have to stay behind.
 *
 * Found rather than named, so a reordered style does not silently put trees
 * back over the labels. The flat forms of these same objects mark the point in
 * the stack where they belong — everything drawn after them is a label of some
 * kind — so the answer is the first symbol layer past the last of those.
 *
 * Returns undefined if the style has none, which puts the layer on top. That is
 * where it used to sit, and it is the right fallback: a satellite basemap has
 * no detail layers, and drawing the objects is better than not.
 */
function firstLabelLayer(map: MaplibreMap): string | undefined {
  const layers = map.getStyle()?.layers ?? []
  let after = -1
  layers.forEach((layer, i) => {
    if (OBJECT_FLAT_LAYERS.includes(layer.id)) after = i
  })
  if (after < 0) return undefined
  return layers.slice(after + 1).find(layer => layer.type === 'symbol')?.id
}


/**
 * The first layer above the imagery, so a layer added before it lies on the
 * photos and under everything drawn over them: labels, overlays, routes.
 */
function firstAboveImagery(map: MaplibreMap): string | undefined {
  return map.getStyle()?.layers?.find(l => !isImageryStyleId(l.id))?.id
}

const NEVER_MATCH = ['literal', false]

export class MaplibreStrategy extends MapStrategy {
  mapInstance: MaplibreMap
  geolocateControl: GeolocateControl
  private streetViewLayerIds: Set<string> = new Set()
  private unwatchTheme?: () => void
  private frameCap?: ReturnType<typeof createFrameCap>
  private tileServerUrl?: string
  private currentBasemap: Basemap = 'standard'
  private imagery: readonly ImagerySource[]
  private photorealistic: { url: string; layer: PhotorealisticLayer } | null = null
  private poiHandlerCleanup: (() => void) | null = null
  /** The two switches gating the building lighting; see `applyBuildingShade`. */
  private buildingShade = true
  private map3dBuildings = true
  private map3dObjects = true
  /** Whether 3D terrain is on, known before the style is built so its detail tiles can ask for the decks. */
  private terrainOn = !!this.options.terrain3d
  private shadowMode = ShadowMode.ALWAYS
  /** Day of the year the plants show, 0-364, or null for today. */
  private plantDay: number | null = null
  private seasons = true
  /** The paint each ground fill was last given, so an unchanged day sets nothing. */
  private groundPaint = new Map<string, string>()
  /** Trees and the rest; see `applyMapObjects`. */
  private objectLayer: ObjectLayer | null = null
  private poiElevation: ReturnType<typeof attachPoiElevation> | null = null
  private bridgeLabels: ReturnType<typeof attachBridgeLabels> | null = null
  private golfPins: ReturnType<typeof attachGolfPins> | null = null
  private indoor: ReturnType<typeof attachIndoor> | null = null
  private campusLabels: ReturnType<typeof attachCampusLabels> | null = null
  private chartPaper: ReturnType<typeof attachChartPaper> | null = null
  private indoorTerrain: ReturnType<typeof attachIndoorTerrain> | null = null
  private indoorFlights: ReturnType<typeof attachIndoorFlights> | null = null
  private indoorBuildings: string[] = []
  /** Set when a click opened a venue's floor plan, so it opens nothing else. */
  private indoorClaimedClick = false
  private objectModels: Promise<Record<string, GlbModel>> | null = null
  private landmarkLayer: LandmarkLayer | null = null
  /** What the tunnels and the landmarks carve into the terrain, together. */
  /** The natural ground the road beds past deck ends ease down to. */
  private bedGround: TerrainSampler | null = null
  private terrainCarver = new TerrainCarver(() => this.mapInstance, (areas, owner) => fineTerrain.focus(areas, owner))
  /** The ids marked replaced, by `source|source-layer`. */
  private replacedFeatures = new Map<string, Set<string | number>>()
  /** The ids marked as shown from inside, likewise. */
  private insideFeatures = new Map<string, Set<string | number>>()

  constructor(
    container: string | HTMLElement,
    options: MapSettings,
    accessToken?: string,
    tileServerUrl?: string,
    imagery: readonly ImagerySource[] = [],
  ) {
    super(container, options, accessToken)
    this.tileServerUrl = tileServerUrl
    this.imagery = imagery
    if (tileServerUrl) recallBarrelmanBuildings(tileServerUrl, DETAIL_TILES)
    // Seed currentBasemap from the persisted map settings so that engine
    // swaps preserve satellite/hybrid mode. Without this, a fresh strategy
    // instance always started on 'standard' and only picked up the real
    // basemap after the user re-toggled it.
    this.currentBasemap = options.basemap ?? 'standard'
    const { center, zoom, bearing, pitch } = options.camera || {}

    this.mapInstance = new MaplibreMap({
      container,
      style: this.buildCurrentStyle(),
      center: center as LngLatLike,
      bearing,
      pitch,
      zoom,
      maxPitch: MAX_PITCH,
      attributionControl: false,
      // A 3× display renders 2.25× the fragments of a 2× cap for sharpness
      // the eye can't use on a moving map — a large GPU/battery cost on
      // phones for no visible gain.
      pixelRatio: Math.min(window.devicePixelRatio || 1, mapRenderBudget(usePowerStore().saver).maxPixelRatio),
      // The default 300ms symbol crossfade keeps the map repainting for
      // ~20 frames after every camera change.
      fadeDuration: 100,
      isolatedCollisionLayers: ISOLATED_COLLISION_LAYERS,
      // Over terrain, draw every fill and line in one draped texture beneath the
      // labels and 3D layers, not one texture and terrain pass per run of them.
      drapeBeneath: true,
      // Disable the engine's built-in north snap — we do north + grid snapping
      // ourselves in map.service (snapRotation) so both settings toggle live.
      bearingSnap: 0,
      // MapLibre 6 made rotation "orbital" by default: the bearing is computed
      // from the cursor's angle about the centre of the screen, so dragging
      // right reverses direction depending on whether you are above or below
      // the middle, like spinning a globe. v4 was linear — horizontal movement
      // mapped straight to bearing wherever the cursor was — which is what this
      // map has always felt like, and what Mapbox does.
      aroundCenter: false,
      // Overscale past the source maxzoom rather than re-clip deeper tiles, so
      // a building keeps one terrain elevation across zooms.
      zoomLevelsToOverscale: undefined,
    })

    this.frameCap = createFrameCap(this.mapInstance)
    this.budgetFrameMs = mapRenderBudget(usePowerStore().saver).minFrameMs
    this.applyFrameCap()

    // A console handle for poking the live map — camera, transform, layers —
    // without wiring anything through the app. Dev builds only.
    if (import.meta.env.DEV) (window as any).__map = this.mapInstance

    // Added for `trigger()` alone — the app draws its own locate button, and
    // the one this control renders is hidden in `Map.vue`. It still goes
    // through `addControl` so `map.remove()` tears its geolocation watch down.
    this.geolocateControl = new GeolocateControl({
      positionOptions: {
        enableHighAccuracy: true,
      },
      trackUserLocation: true,
      showUserLocation: true,
      showAccuracyCircle: true,
    })

    // Answers for the POI badges, which the style names but the sprite cannot
    // carry — see `poi-badge.ts`. Set on the map rather than per style, since
    // the resolver survives a style swap and every flavor needs it.
    registerPoiBadges(this.mapInstance as unknown as BadgeHost)

    this.setupPoiClickHandling()
    this.addControls()
    this.configureEventListeners()

    const theme = useThemeStore()
    this.unwatchTheme = watch(
      () => theme.accentColor,
      () => this.updateStreetViewColors(),
    )

    void this.adoptBarrelmanBuildings()
  }

  /**
   * Move the 3D buildings onto Barrelman's source once it is serving them.
   *
   * The style is built on the last answer this tile server gave, or on the
   * `detail` bundle if it has never been asked, and this checks it — see
   * `barrelman-buildings.ts`. One tile request per session, and a style
   * rebuild only when the answer differs from what the style was built on.
   */
  private async adoptBarrelmanBuildings() {
    if (!this.tileServerUrl) return
    const base = this.tileServerUrl
    // The bundle first, since that is what the extrusion normally reads. A
    // Barrelman from before bundles 404s `detail` but serves `buildings_3d`
    // itself, and then the style reads that source directly instead: it is the
    // only one with a building per OSM element, which is what lets a landmark
    // hide exactly the buildings it replaces. The basemap merges every building
    // of one height in a tile into a single feature.
    // The question is whether the server has buildings at all, so the tile
    // asked about has to be one with buildings in it. Zoomed out, the map's
    // centre is as likely open ocean, an empty tile that answers nothing yet
    // still rebuilt the whole style; ask about midtown Manhattan instead.
    const centre = this.mapInstance.getZoom() >= 12 ? this.mapInstance.getCenter() : { lng: -73.9857, lat: 40.7484 }
    const builtOn = barrelmanBuildingsTiles()
    await probeBarrelmanBuildings((z, x, y) => `${base}/${DETAIL_TILES}/${z}/${x}/${y}`, centre, DETAIL_TILES)
    if (!barrelmanBuildingsReady())
      await probeBarrelmanBuildings((z, x, y) => `${base}/${BUILDING_3D_TILES}/${z}/${x}/${y}`, centre, BUILDING_3D_TILES)
    rememberBarrelmanBuildings(base)
    // Only when the answer differs from what the style was built on: the last
    // session's answer, or the bundle on a first visit (see
    // `recallBarrelmanBuildings`). Rebuilding for the same answer would throw
    // the map's tiles away and fetch them all again, in front of the user.
    if (barrelmanBuildingsTiles() !== builtOn) this.reloadStyle()
  }

  addControls() {
    // The map is otherwise unreachable from the console; `parchment-bench` lets load benchmarks reach it in production.
    if (import.meta.env.DEV || localStorage.getItem('parchment-bench')) (window as any).__parchmentMap = this.mapInstance

    this.mapInstance.addControl(
      new AttributionControl({
        compact: true,
        customAttribution: [MILKY_WAY_ATTRIBUTION, CLOUDS_ATTRIBUTION, MOON_ATTRIBUTION],
      }),
      'bottom-left',
    )
    this.mapInstance.addControl(this.geolocateControl, 'top-left')
  }

  configureEventListeners() {
    this.mapInstance.on('load', () => {
      mapEventBus.emit('load', this.mapInstance)
    })
    this.mapInstance.on('pitch', () => this.updateCameraProjection())
    this.mapInstance.on('pitch', () => this.updateGolfPins())
    // The plan view's clip planes are scaled by a camera distance that moves
    // with the viewport height, so a resize has to recompute them.
    this.mapInstance.on('resize', () => this.updateCameraProjection())
    // Under the globe, zoom is what decides whether a sphere or a flat map is
    // being drawn — and so whether the plan view gets its camera. The setters
    // inside are all guarded on the answer changing, so the frames where it
    // does not cost a couple of reads.
    this.mapInstance.on('zoom', () => this.updateCameraProjection())
    // A quarter of a degree a minute: five is far finer than the eye needs and
    // costs one trig evaluation. A hidden tab skips the tick — the next one,
    // or the next moveend, catches the sun up.
    this.sunTimer = setInterval(() => {
      if (!document.hidden) this.updateSunShadow()
    }, 5 * 60 * 1000)
    // Style load fires on the initial style load AND on every subsequent
    // setStyle() call (theme change, basemap change, map style change). We
    // use this single listener to re-emit to the mapEventBus so that
    // map.service re-registers all custom layers after the style is replaced.
    //
    // Note: setupPoiHandlers() is idempotent — it early-returns if handlers
    // are already attached, because MapLibre's layer-scoped delegates use
    // getLayer() on each event and automatically adapt to style changes.
    this.poiElevation = attachPoiElevation(this.mapInstance, () => this.map3dBuildings)
    this.bridgeLabels = attachBridgeLabels(this.mapInstance, () => this.deckLayer && { surfaceAt: (lng, lat) => this.deckLayer?.surfaceAt(lng, lat) ?? null, footprints: () => this.deckLayer?.footprints() ?? null, version: this.deckLayer.version })
    this.golfPins = attachGolfPins(this.mapInstance)
    this.indoorTerrain = attachIndoorTerrain(this.mapInstance, fineTerrain, this.terrainCarver)
    this.indoorFlights = attachIndoorFlights(this.mapInstance, () => (this.options.theme === 'dark' ? 'dark' : 'light'))
    this.chartPaper = attachChartPaper(this.mapInstance, () => (this.options.theme === 'dark' ? 'dark' : 'light'))
    this.campusLabels = attachCampusLabels(this.mapInstance)
    this.indoor = attachIndoor(this.mapInstance, {
      focus: focus => {
        this.indoorFlights?.refresh()
        this.fadeBuildings(showsBasement(focus) ? BASEMENT_BUILDING_OPACITY : 1)
        this.fadeSurface(showsBasement(focus))
        mapEventBus.emit('indoor', focus)
      },
      buildings: refs => {
        this.indoorBuildings = refs
        this.hideIndoorBuildings(refs)
        this.landmarkLayer?.setIndoorBuildings(refs)
      },
      clickable: () => {
        const tools = useMapToolsStore()
        return tools.activeTool !== 'measure' && !tools.rawClickCapture
      },
      claimClick: () => {
        this.indoorClaimedClick = true
      },
    })
    // Overlays such as the cycling network add tunnel layers of their own later.
    this.mapInstance.on('styledata', () => {
      this.muteFlatTunnels()
      this.elevateLines()
    })
    this.mapInstance.on('style.load', () => {
      this.mapInstance.addLayer(new GlobeSky(() => this.currentBasemap !== 'standard', () => this.currentBasemap === 'standard' && themeEngraved(this.options.mapStyle), mapTime))
      // The old decks' labels are not this style's to leave out.
      this.bridgeLabelKey = null
      this.groundPaint.clear()
      this.overlays.clear()
      this.reapplyBasemapFilters()
      this.setupPoiHandlers()
      this.updateCameraProjection()
      // A style swap drops the custom layer and restores the extrusion's own
      // opacity, so the shading has to be re-added rather than merely left be.
      this.applyBuildingShade()
      this.updateRoofEdge()
      // Dropped with the old style.
      this.photorealistic = null
      void this.applyPhotorealistic()
      // A style swap drops custom layers with it, and rebuilds the flat form's
      // visibility from the stylesheet. A dropped layer must stop casting too:
      // its buffers went with the old style.
      if (this.objectLayer) {
        shadowCasters.delete(this.objectLayer)
        this.objectLayer.detach(this.mapInstance)
      }
      this.objectLayer = null
      void this.applyMapObjects()
      // The new style has its own building filters and no landmark layer.
      if (this.landmarkLayer) shadowCasters.delete(this.landmarkLayer)
      this.landmarkLayer = null
      if (this.deckLayer) shadowCasters.delete(this.deckLayer)
      this.deckLayer = null
      this.mutedBridges.clear()
      if (this.tunnelLayer) shadowCasters.delete(this.tunnelLayer)
      this.tunnelLayer = null
      this.mutedTunnels.clear()
      this.tunnelChecked.clear()
      this.replacedFeatures.clear()
      this.insideFeatures.clear()
      this.fadedSurface.clear()
      // After the basemap rather than with it: a city's landmark models run to
      // megabytes, and placing them reads every building in view, all of it
      // competing with the first screen of tiles for the connection and the
      // main thread. The style this was for may be gone by then.
      const style = this.mapInstance.style
      this.landmarksAfterTiles = style
      void this.firstTilesLaidOut().then(() => {
        if (this.landmarksAfterTiles !== style) return
        this.landmarksAfterTiles = null
        if (this.mapInstance.style === style) this.applyLandmarks()
      })
      mapEventBus.emit('style.load', this.mapInstance)
    })
    this.mapInstance.on('move', () => {
      mapEventBus.emit('move', {
        center: this.mapInstance.getCenter(),
        zoom: this.mapInstance.getZoom(),
        bearing: this.mapInstance.getBearing(),
        pitch: this.mapInstance.getPitch(),
      })
    })
    // While the camera moves a frame is the map's to draw: background work gets half its share of it.
    this.mapInstance.on('movestart', () => setFrameTaskBudget(MOVING_TASK_BUDGET))
    this.mapInstance.on('moveend', () => setFrameTaskBudget(RESTING_TASK_BUDGET))
    onViewSettled(this.mapInstance, () => {
      this.updateSunShadow()
      this.applyYear()
      mapEventBus.emit('moveend', {
        center: this.mapInstance.getCenter(),
        zoom: this.mapInstance.getZoom(),
        bearing: this.mapInstance.getBearing(),
        pitch: this.mapInstance.getPitch(),
      })
    })
    onRotationGestureSettled(this.mapInstance, () => {
      mapEventBus.emit('rotateend', {
        center: this.mapInstance.getCenter(),
        zoom: this.mapInstance.getZoom(),
        bearing: this.mapInstance.getBearing(),
        pitch: this.mapInstance.getPitch(),
      })
    })
    this.mapInstance.on('click', e => {
      if (this.indoorClaimedClick) {
        this.indoorClaimedClick = false
        return
      }
      // Debounce to allow POI click handler to fire first and cancel this
      if (this.clickDebounceTimer) {
        clearTimeout(this.clickDebounceTimer)
      }

      this.clickDebounceTimer = window.setTimeout(() => {
        mapEventBus.emit('click', {
          lngLat: e.lngLat,
          point: e.point,
        })
        this.clickDebounceTimer = null
      }, 50)
    })
    this.mapInstance.on('contextmenu', e => {
      e.preventDefault()
      this.emitContextMenu(e.lngLat, e.point)
    })

    this.mapInstance.on('click', 'mapillary-image', e => {
      if (useMapToolsStore().rawClickCapture) return
      const data = {
        lngLat: e.lngLat,
        point: e.point,
        image: (e.features?.[0]?.properties as MapillaryImage) || undefined,
      }
      this.dispatchPoiClick(e, () => {
        mapEventBus.emit('click:mapillary-image', data)
      })
    })
    // Change pointers on hover
    this.mapInstance.on('mouseenter', 'mapillary-image', () => {
      if (
        !useMapToolsStore().rawClickCapture
        && mapPoiClickPolicy.enabled
      ) this.mapInstance.getCanvas().style.cursor = 'pointer'
    })
    this.mapInstance.on('mouseleave', 'mapillary-image', () => {
      if (!useMapToolsStore().rawClickCapture) {
        this.mapInstance.getCanvas().style.cursor = ''
      }
    })
  }





  setDirections(directions: Directions) {
    this.unsetDirections()

    directions.legs.forEach((leg, index) => {
      const shape = decodeShape(leg.shape)

      this.mapInstance.addSource(`route-${index}`, {
        type: 'geojson',
        data: {
          type: 'Feature',
          properties: {},
          geometry: {
            type: 'LineString',
            coordinates: shape.map(([lat, lon]) => [lon, lat]),
          },
        },
      })

      this.mapInstance.addLayer({
        id: `route-case-${index}`,
        type: 'line',
        source: `route-${index}`,
        slot: 'middle',
        layout: {
          'line-join': 'round',
          'line-cap': 'round',
        },
        paint: {
          'line-color': palette.forest[600],
          'line-width': 8,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any)

      this.mapInstance.addLayer({
        id: `route-${index}`,
        type: 'line',
        source: `route-${index}`,
        slot: 'middle',
        layout: {
          'line-join': 'round',
          'line-cap': 'round',
        },
        paint: {
          'line-color': palette.forest[400],
          'line-width': 5,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any)
    })

    // Add Vue component markers for each stop instead of circle layers
    directions.locations.forEach((location, index) => {
      this.addVueMarker(
        `route-stop-${index}`,
        { lat: location.lat, lng: location.lon },
        WaypointMarker,
        {
          type:
            index === 0
              ? 'origin'
              : index === directions.locations.length - 1
                ? 'destination'
                : 'waypoint',
        },
      )
    })

    // Get all route coordinates
    const allCoordinates: mapboxgl.LngLatLike[] = directions.legs.flatMap(
      leg => {
        const shape = decodeShape(leg.shape)
        return shape.map(([lat, lon]) => [lon, lat] as mapboxgl.LngLatLike)
      },
    )

    // Create a bounds object that encompasses all coordinates
    const bounds = allCoordinates.reduce(
      (bounds, coord) => {
        return bounds.extend(coord)
      },
      new LngLatBounds(allCoordinates[0], allCoordinates[0]),
    )

    // Fit the map to show the entire route with padding
    this.mapInstance.fitBounds(bounds, {
      padding: Math.min(window.innerWidth * 0.2, 400),
      duration: 400,
      easing: t => t * (2 - t),
      bearing: this.mapInstance.getBearing(), // Preserve current bearing
    })
  }


  setPegman(pegman: Pegman) {
    if (!this.mapInstance.getSource('pegman')) {
      createPegmanLayers(this.mapInstance, false)
    }
    const source = this.mapInstance.getSource('pegman') as GeoJSONSource
    if (source) {
      source.setData(updatePegmanData({ ...pegman, visible: true }))
    }
  }


  setPoiLabels(value: boolean) {
    this.setLayerGroupVisibility('poi', [...layerGroups.poi, ...layerGroups.detailLabels], value)
  }

  setRoadLabels(value: boolean) {
    this.setLayerGroupVisibility('roadLabels', layerGroups.roadLabels, value)
  }

  setTransitLabels(value: boolean) {
    this.setLayerGroupVisibility('transit', layerGroups.transit, value)
  }

  setPlaceLabels(value: boolean) {
    this.setLayerGroupVisibility('placeLabels', layerGroups.placeLabels, value)
  }

  setBasemapGroup(name: string, value: boolean) {
    const ids = (layerGroups as Record<string, string | string[]>)[name]
    if (!Array.isArray(ids)) return
    this.setLayerGroupVisibility(name, ids, value)
  }


  setIndoorMaps(value: boolean) {
    const visibility = value ? 'visible' : 'none'
    for (const id of this.mapInstance.getLayersOrder())
      if (id.startsWith(INDOOR_LAYER_PREFIX)) this.mapInstance.setLayoutProperty(id, 'visibility', visibility)
    this.indoor?.setEnabled(!!value)
    this.indoorTerrain?.setEnabled(!!value)
    this.indoorFlights?.setEnabled(!!value)
  }

  requestIndoorLevel(request: FloorRequest | null) {
    this.indoor?.requestLevel(request)
  }

  setIndoorLevel(level: number | null) {
    this.indoor?.setLevel(level)
  }

  private buildingOpacity = 1

  /** The surface's opacity alongside the buildings', on the same ease. */
  private surfaceOpacity() {
    const t = (1 - this.buildingOpacity) / (1 - BASEMENT_BUILDING_OPACITY)
    return 1 - t * (1 - BASEMENT_SURFACE_OPACITY)
  }
  private buildingFade = 0
  /** Each faded layer's opacity paint as it was, to put back. */
  private fadedSurface = new Map<string, Partial<Record<PaintProperty, any>>>()

  /** Fades every layer but the floor plan's and the buildings' while a basement is shown. */
  private fadeSurface(fade: boolean) {
    const map = this.mapInstance
    if (!fade) {
      for (const [id, paint] of this.fadedSurface)
        if (map.getLayer(id)) for (const [property, value] of Object.entries(paint)) map.setPaintProperty(id, property as PaintProperty, value as any)
      this.fadedSurface.clear()
      return
    }
    for (const id of map.getLayersOrder()) {
      const layer = map.getLayer(id)
      if (!layer || this.fadedSurface.has(id) || id.startsWith(INDOOR_LAYER_PREFIX) || isOverlay(layer) || layer.sourceLayer === BUILDING_3D_TILES) continue
      const current = (property: string) => map.getPaintProperty(id, property as PaintProperty)
      const faded: Record<string, any> = fadedPaint(layer.type, current, BASEMENT_SURFACE_OPACITY)
      const properties = Object.keys(faded) as PaintProperty[]
      if (!properties.length) continue
      this.fadedSurface.set(id, Object.fromEntries(properties.map(p => [p, current(p)])))
      for (const property of properties) map.setPaintProperty(id, property, faded[property])
    }
  }

  /** Eases the 3D buildings to `target` opacity: see-through over a basement, solid otherwise. */
  private fadeBuildings(target: number) {
    cancelAnimationFrame(this.buildingFade)
    const from = this.buildingOpacity
    if (from === target) return
    const start = performance.now()
    const step = (now: number) => {
      const t = Math.min(1, (now - start) / 300)
      this.buildingOpacity = from + (target - from) * t * (2 - t)
      const shade = liveBuildingShade()
      this.landmarkLayer?.setOpacity(this.buildingOpacity)
      this.objectLayer?.setOpacity(this.surfaceOpacity())
      this.deckLayer?.setOpacity(this.surfaceOpacity())
      if (shade) shade.opacity = this.buildingOpacity
      if (this.mapInstance.getLayer(layerGroups.building3d) && this.map3dBuildings)
        this.mapInstance.setPaintProperty(layerGroups.building3d, 'fill-extrusion-opacity', this.buildingOpacity)
      this.mapInstance.triggerRepaint()
      if (t < 1) this.buildingFade = requestAnimationFrame(step)
    }
    this.buildingFade = requestAnimationFrame(step)
  }

  setMap3dBuildings(value: boolean) {
    const buildingLayerId = layerGroups.building3d
    if (!this.mapInstance.getLayer(buildingLayerId)) return

    if (value) {
      // Restore exactly what the style defines, zoom ramp included, rather
      // than a literal height that would skip the grow-in.
      this.mapInstance.setPaintProperty(
        buildingLayerId,
        'fill-extrusion-height',
        replaceablePaint('fill-extrusion', 'fill-extrusion-height', BUILDING_HEIGHT_EXPRESSION),
      )
      this.mapInstance.setPaintProperty(
        buildingLayerId,
        'fill-extrusion-base',
        BUILDING_BASE_EXPRESSION,
      )
    } else {
      this.mapInstance.setPaintProperty(
        buildingLayerId,
        'fill-extrusion-height',
        // Still a zoom curve: a feature state written before the tiles are laid out again is read through the old one's shape.
        replaceablePaint('fill-extrusion', 'fill-extrusion-height', ['interpolate', ['linear'], ['zoom'], 14, 0, 14.4, 0]),
      )
      this.mapInstance.setPaintProperty(
        buildingLayerId,
        'fill-extrusion-base',
        0,
      )
    }
    this.map3dBuildings = value
    this.applyBuildingShade()
    this.poiElevation?.refresh()
  }

  /**
   * Trees as models rather than as the flat marks that stand in for them.
   *
   * The two forms come from the same vector source, so this is a swap rather
   * than a load: the circle layer is hidden and the object layer draws the same
   * features. Models are fetched once, on the first time the setting is turned
   * on, so a user who never enables it never pays for them.
   */
  override setMap3dObjects(value: boolean) {
    this.map3dObjects = value
    void this.applyMapObjects()
    for (const id of layerGroups.poi) this.applyBasemapFilter(id)
    this.applyLandmarks()
  }

  /**
   * Landmarks ride on the 3D objects setting: they are models standing in the
   * scene like the trees, and a user who has turned models off wants none.
   *
   * The layer loads its own models, lazily and per landmark, so turning it on
   * costs nothing until one is in view.
   */
  /** The style whose landmarks wait for its first tiles; see the `style.load` handler. */
  private landmarksAfterTiles: unknown = null

  private applyLandmarks() {
    const map = this.mapInstance
    const want = this.objectsShown() && !!this.tileServerUrl && !!map.getSource(LANDMARK_SOURCE)
    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    // Settings applied while the first tiles load land here too; the wait adds the layer.
    if (want && this.landmarksAfterTiles && this.landmarksAfterTiles === map.style) return

    if (!want) {
      const layer = this.landmarkLayer
      if (layer) {
        shadowCasters.delete(layer)
        // Removing it hands the buildings back, through `onReplace([])`.
        if (map.getLayer(layer.id)) map.removeLayer(layer.id)
      }
      this.landmarkLayer = null
      return
    }
    if (this.landmarkLayer && map.getLayer(LANDMARK_LAYER_ID)) {
      this.landmarkLayer.setFlavor(this.landmarkFlavor(flavor))
      return
    }

    const base = this.tileServerUrl!
    const layer: LandmarkLayer = new LandmarkLayer({
      id: LANDMARK_LAYER_ID,
      source: LANDMARK_SOURCE,
      sourceLayer: LANDMARK_TILES,
      modelUrl: file => `${base}/${LANDMARK_TILES}/models/${file}`,
      flavor: this.landmarkFlavor(flavor),
      carver: this.terrainCarver,
      heights: (z, x, y) => fineTerrain.heights(z, x, y),
      onSurfaces: () => {
        if (this.landmarkLayer === layer) this.objectLayer?.regather()
      },
      // Ignored once this layer is no longer the live one: a style swap
      // removes it after the next style's filters are already in place.
      onReplace: replaced => {
        if (this.landmarkLayer === layer) this.hideReplacedBuildings(replaced)
      },
      buildings: this.buildingSources(),
      onAttribution: credits => {
        if (this.landmarkLayer === layer) this.creditLandmarks(credits)
      },
    })
    this.landmarkLayer = layer
    layer.setIndoorBuildings(this.indoorBuildings)
    layer.setOpacity(this.buildingOpacity)
    shadowCasters.add(layer)
    // Beside the other models: above the buildings, below every label.
    map.addLayer(layer as any, firstLabelLayer(map))
  }

  /**
   * Put the credits of the models on screen into the map's attribution.
   *
   * Set on the landmark source itself, so the attribution control lists it
   * beside OpenStreetMap's and drops it with the rest when the source goes.
   * The control only re-reads sources on a metadata event, so one is fired;
   * the landmark layer hears it too, and finds nothing changed.
   */
  private creditLandmarks(credits: string[]) {
    const map = this.mapInstance
    const source = map.getSource(LANDMARK_SOURCE) as { attribution?: string } | undefined
    if (!source) return
    source.attribution = credits.join(' · ') || undefined
    map.fire('sourcedata', { dataType: 'source', sourceDataType: 'metadata', sourceId: LANDMARK_SOURCE })
  }

  /**
   * Mark the buildings a landmark replaces, in every source that holds them,
   * so nothing of the old building shows through the model: the extrusion,
   * its roof-colour twin, the roof edge and the flat footprint all read the
   * mark (see `hidingReplaced`). A coaster's track ways are among its refs, so
   * the same pass takes them out of the track and its casing.
   */
  private hideReplacedBuildings({ refs, featureIds }: { refs: string[]; featureIds: number[] }) {
    this.markFeatures(REPLACED_STATE, this.replacedFeatures, sourceLayer => replacedIds(sourceLayer, refs, featureIds))
  }

  /** Mark the buildings a floor plan is showing the inside of, which the same layers leave out. */
  private hideIndoorBuildings(refs: string[]) {
    this.markFeatures(INSIDE_STATE, this.insideFeatures, sourceLayer => (sourceLayer === BUILDING_3D_TILES ? refs : []))
  }

  /** Set a feature state on the ids each replaceable source-layer should carry it on, and clear it from those it held before. */
  private markFeatures(state: string, marked: Map<string, Set<string | number>>, idsIn: (sourceLayer: string) => Array<string | number>) {
    const map = this.mapInstance
    const held = new Map<string, { source: string; sourceLayer: string }>()
    // By id, not `getStyle()`: that serialises the whole style, and landmarks report on every pan.
    for (const id of map.getLayersOrder()) {
      const layer = map.getLayer(id)
      if (layer?.sourceLayer && REPLACEABLE_SOURCE_LAYERS.includes(layer.sourceLayer)) held.set(`${layer.source}|${layer.sourceLayer}`, { source: layer.source, sourceLayer: layer.sourceLayer })
    }
    for (const [key, { source, sourceLayer }] of held) {
      const before = marked.get(key) ?? new Set()
      const now = new Set(idsIn(sourceLayer))
      for (const id of now) if (!before.has(id)) map.setFeatureState({ source, sourceLayer, id }, { [state]: true })
      for (const id of before) if (!now.has(id)) map.removeFeatureState({ source, sourceLayer, id }, state)
      marked.set(key, now)
    }
  }

  /**
   * Every source and source-layer the style draws buildings from, for the
   * landmark layer's footprint test. Not the coaster tracks: see
   * `REPLACEABLE_SOURCE_LAYERS` for why those go by ref alone.
   */
  private buildingSources(): Array<{ source: string; sourceLayer: string }> {
    const seen = new Map<string, { source: string; sourceLayer: string }>()
    for (const layer of this.mapInstance.getStyle()?.layers ?? []) {
      const sourceLayer = (layer as any)['source-layer']
      const source = (layer as any).source
      if (sourceLayer === 'building' || sourceLayer === BUILDING_3D_TILES)
        seen.set(`${source}/${sourceLayer}`, { source, sourceLayer })
    }
    return [...seen.values()]
  }

  private async applyMapObjects() {
    await this.applyObjectLayer()
    if (!this.mapInstance.style?._loaded) return
    this.applyDecks()
  }

  private golfPinsStanding: boolean | null = null

  /** Hands the flat pin over to the 3D flagstick, only when pitched enough for it to read. */
  private updateGolfPins(force = false) {
    const map = this.mapInstance
    const standing = golfFlagStanding(this.map3dObjects, map.getPitch())
    if (!force && standing === this.golfPinsStanding) return
    this.golfPinsStanding = standing
    if (map.getLayer(GOLF_PIN_LAYER)) {
      map.setPaintProperty(GOLF_PIN_LAYER, 'icon-opacity', golfPinOpacity(standing))
    }
  }

  /**
   * Resolves once the first screen of tiles has been laid out, or after
   * FIRST_TILES_WAIT_MS. The object models — some hundred and fifty of them —
   * and the landmarks are decoration on top of those tiles; started alongside
   * them, they compete with the tiles and the MapLibre worker for the
   * connection and the main thread, and the ground arrives last.
   */
  private firstTilesLaidOut(): Promise<void> {
    const map = this.mapInstance
    return new Promise(resolve => {
      let done = false
      const finish = () => {
        if (done) return
        done = true
        map.off('data', check)
        clearTimeout(timer)
        resolve()
      }
      // On a vector tile's arrival only: before the first is asked for there
      // is nothing in flight and `areTilesLoaded` is trivially true, and the
      // app's own GeoJSON sources answer at once, while the basemap's tiles
      // are still on their way.
      const check = (e: any) => {
        if (e?.tile && map.getSource(e.sourceId)?.type === 'vector' && map.areTilesLoaded()) finish()
      }
      const timer = setTimeout(finish, FIRST_TILES_WAIT_MS)
      map.on('data', check)
    })
  }

  private async applyObjectLayer() {
    const map = this.mapInstance
    // Muted rather than hidden: see `TREE_OPACITY`.
    const flat = () => {
      for (const id of OBJECT_FLAT_LAYERS) {
        const layer = map.getLayer(id)
        if (!layer) continue
        map.setPaintProperty(
          id,
          layer.type === 'line' ? 'line-opacity' : 'circle-opacity',
          this.objectsShown() ? 0 : TREE_OPACITY,
        )
      }
      this.updateGolfPins(true)
      this.applyGround()
    }

    if (!this.objectsShown()) {
      if (this.objectLayer) shadowCasters.delete(this.objectLayer)
      if (this.objectLayer && map.getLayer(this.objectLayer.id)) {
        map.removeLayer(this.objectLayer.id)
      }
      this.objectLayer = null
      flat()
      return
    }

    this.objectModels ??= this.firstTilesLaidOut().then(() => loadModelPack(OBJECT_MODEL_PACK))

    let models: Record<string, GlbModel>
    try {
      models = await this.objectModels
    } catch (error) {
      // A model that will not load leaves the flat form drawing, which is a
      // complete map rather than a hole where the trees were.
      console.error('3D objects: could not load models', error)
      this.objectModels = null
      this.map3dObjects = false
      flat()
      return
    }

    // The setting may have been turned back off, or the style swapped, while
    // the models were in flight.
    if (!this.objectsShown()) return flat()
    if (!map.style?._loaded) return

    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    // Already drawing: a flavor change is a uniform, not a rebuild.
    if (map.getLayer(OBJECT_LAYER_ID) && this.objectLayer) {
      this.objectLayer.setFlavor(objectPalette(flavor), seasonRamps(flavor, this.seasons))
      this.objectLayer.setYear(this.plantYear())
      return flat()
    }

    this.objectLayer = new ObjectLayer(OBJECT_SPECS, models, objectPalette(flavor), {
      id: OBJECT_LAYER_ID,
      solid: OBJECT_SOLID,
      seasons: { ramps: seasonRamps(flavor, this.seasons), deciduous: DECIDUOUS, year: this.plantYear() },
      standOn: (lng, lat, along) => this.deckLayer?.standOn(lng, lat, along) ?? null,
      surfaceAt: (lng, lat) => this.deckLayer?.surfaceAt(lng, lat) ?? null,
      landmarkAt: (lng, lat) => this.landmarkLayer?.standOn(lng, lat) ?? null,
    })
    // Above the buildings, below every label. Against the buildings the depth
    // buffer decides — both write depth, so a tree in front of a tower hides
    // part of it — but a symbol layer ignores depth entirely, so the only thing
    // keeping a tree from covering a place marker is drawing it first.
    map.addLayer(this.objectLayer as any, firstLabelLayer(map))
    this.objectLayer.setOpacity(this.surfaceOpacity())
    shadowCasters.add(this.objectLayer)
    flat()
  }

  private deckLayer: BakedBridgeLayer | null = null
  /** Flat bridge layers left undrawn under the decks. */
  private mutedBridges = new Set<string>()
  /** The deck version the road labels were last clipped to. */
  private bridgeLabelKey: number | null = null
  private tunnelLayer: TunnelLayer | null = null
  private deckListeners = new Set<() => void>()

  deckHeight(lng: number, lat: number, along?: [number, number]): number | null {
    return this.deckLayer?.standOn(lng, lat, along) ?? null
  }

  groundHeight(lng: number, lat: number): number | null {
    return this.mapInstance.getTerrain?.() ? this.mapInstance.queryTerrainElevation?.([lng, lat]) ?? null : null
  }

  onDecksChanged(listener: () => void): () => void {
    this.deckListeners.add(listener)
    return () => this.deckListeners.delete(listener)
  }

  private deckRouteColors: { route: string; casing: string } | null = null
  /** The landmarks' flavor in this map style: their trees the object layer's and their lawns the basemap's grass, both in the plants' season. */
  private landmarkFlavor(flavor: 'light' | 'dark') {
    const style = this.options.mapStyle
    const year = this.plantYear()
    const leaves = Object.entries(seasonRamps(flavor, this.seasons)).flatMap(([role, ramp]) =>
      [[role, rampAt(ramp, year, 0).color], [`${role}-alt`, rampAt(ramp, year, 1).color]])
    const grass = this.seasons ? groundColor('Grass', flavor, year, style) : baseGroundColor('Grass', flavor, style)
    return landmarkFlavor(flavor, style, { ...objectPalette(flavor), ...Object.fromEntries(leaves) }, grass)
  }

  private deckPalette(flavor: 'light' | 'dark') {
    const colors = this.deckRouteColors
    const base = deckPalette(flavor, this.options.mapStyle)
    return colors ? withRouteColors(base, colors.route, colors.casing) : base
  }

  setDeckRouteColors(colors: { route: string; casing: string } | null) {
    if (colors?.route === this.deckRouteColors?.route && colors?.casing === this.deckRouteColors?.casing) return
    this.deckRouteColors = colors
    this.deckLayer?.setPalette(this.deckPalette(this.options.theme === 'dark' ? 'dark' : 'light'))
  }

  private deckRouteTrack: RouteTrack | null = null
  trackDeckRoute(track: RouteTrack | null) {
    this.deckRouteTrack = track
    this.deckLayer?.setTravelled(-1)
    this.deckLayer?.refreshRoutes()
  }

  setDeckRouteTravelled(metres: number) {
    this.deckLayer?.setTravelled(metres)
  }

  private centerLifted = false
  liftCenter(metres: number) {
    const map = this.mapInstance
    if (metres > 0) {
      const center = map.getCenter()
      const ground = this.groundHeight(center.lng, center.lat) ?? 0
      if (!this.centerLifted) map.setCenterClampedToGround(false)
      this.centerLifted = true
      map.setCenterElevation(ground + metres)
    } else if (this.centerLifted) {
      this.centerLifted = false
      map.setCenterClampedToGround(true)
    }
  }
  /** Flat tunnel layers muted from street zoom, with the opacity each had. */
  private mutedTunnels = new Map<string, unknown>()
  /** Layers `muteFlatTunnels` has already judged. */
  private tunnelChecked = new Set<string>()

  /**
   * Bridges as 3D decks and tunnels as cuts down to their portals, with the
   * terrain and 3D objects both on: each stands on or digs into the ground the
   * terrain gives, so without it they would float. The flat layers are muted
   * under them rather than hidden, so their tiles keep loading for them to read.
   */
  private applyDecks() {
    const map = this.mapInstance
    const active = this.decksWanted() && !!map.getTerrain?.()
    const drawn = this.objectsShown()
    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    // Probed rather than read off `getStyle()`, which the deck layer would otherwise serialise on every styledata.
    const routes = () => {
      const ids: string[] = []
      for (let i = 0; map.getSource(`route-${i}`); i++) ids.push(`route-${i}`)
      for (const group of this.layerGroups.values()) if (group instanceof TripGroup) ids.push(...group.routeSources())
      if (map.getSource(GUIDANCE_ROUTE_SOURCE)) ids.push(GUIDANCE_ROUTE_SOURCE)
      return ids
    }
    if (active && drawn && !this.tunnelLayer) {
      this.tunnelLayer = new TunnelLayer({ tiles: this.tileServerUrl ? buildTileUrl(this.tileServerUrl, TUNNEL_CUT_TILES) : '' }, deckPalette(flavor, this.options.mapStyle), { terrain: fineTerrain, carver: this.terrainCarver })
      shadowCasters.add(this.tunnelLayer)
      map.addLayer(this.tunnelLayer as any, firstLabelLayer(map))
    } else if (!(active && drawn) && this.tunnelLayer) {
      shadowCasters.delete(this.tunnelLayer)
      if (map.getLayer(this.tunnelLayer.id)) map.removeLayer(this.tunnelLayer.id)
      this.tunnelLayer = null
    }
    if (active && !this.deckLayer) {
      this.deckLayer = new BakedBridgeLayer(
        { profiles: { source: DETAIL_SOURCE, layer: BRIDGE_DECK_TILES }, routes, track: id => (id === GUIDANCE_ROUTE_SOURCE ? this.deckRouteTrack : null), hd: () => !!this.builtHdRoads },
        this.deckPalette(flavor),
      )
      this.deckLayer.setOpacity(this.surfaceOpacity())
      this.deckLayer.setDrawn(drawn)
      this.deckLayer.onBuilt = () => {
        this.objectLayer?.refresh()
        this.applyDecks()
        for (const listener of this.deckListeners) listener()
      }
      shadowCasters.add(this.deckLayer)
      // Under the objects: a deck end is drawn toward the eye, and what stands on it must be drawn after.
      map.addLayer(this.deckLayer as any, map.getLayer(OBJECT_LAYER_ID) ? OBJECT_LAYER_ID : firstLabelLayer(map))
    } else if (!active && this.deckLayer) {
      shadowCasters.delete(this.deckLayer)
      if (map.getLayer(this.deckLayer.id)) map.removeLayer(this.deckLayer.id)
      this.deckLayer = null
    }
    const detail = map.getSource(DETAIL_SOURCE) as { tiles?: string[]; setTiles?: (tiles: string[]) => void } | undefined
    const tiles = detail?.tiles?.[0] && withDeckPieces(detail.tiles[0], this.decksWanted() && this.terrainOn)
    if (tiles && tiles !== detail!.tiles![0]) detail!.setTiles!([tiles])
    const covered = active && !!this.deckLayer?.covered
    const labelKey = covered ? this.deckLayer!.version : null
    // By id, not `getStyle()`, which serialises the whole style on every deck that arrives.
    const layers = map.getLayersOrder().map(id => map.getLayer(id)).filter(layer => !!layer).map(layer => ({ id: layer.id, type: layer.type, 'source-layer': layer.sourceLayer }))
    // A name or arrow placed along a bridge stands on its deck rather than on the ground beneath.
    if (labelKey !== this.bridgeLabelKey) this.bridgeLabels?.update()
    this.bridgeLabelKey = labelKey
    for (const { id } of layers.filter(isFlatBridge)) {
      if (covered === this.mutedBridges.has(id)) continue
      map.setLayerMuted(id, covered)
      if (covered) this.mutedBridges.add(id)
      else this.mutedBridges.delete(id)
    }
    const stands = drawn ? this.deckLayer?.standing() ?? [] : []
    this.terrainCarver.set(ROOFED_DECKS, new Map([...roofCuts(stands)].map(([key, f]) => [key, cutCarving(f)])), { rank: 2, focus: true })
    this.bedGround = stands.length ? terrainSampler(map, this.bedGround, () => this.applyDecks(), template => (template === TERRAIN_TILES ? (z, x, y) => fineTerrain.heights(z, x, y) : undefined)) : this.bedGround
    const ground = this.bedGround?.ground
    const beds = ground ? bedsOf(stands, p => ground.at(p)) : []
    this.terrainCarver.set(DECK_BEDS, new Map(beds.map(bed => [bed.key, { bounds: bed.bounds, carve: (tile, at) => bedTile(tile, at, bed.bounds, beds) }])), { rank: 3, focus: true })
    this.terrainCarver.carveTiles()
    this.muteFlatTunnels()
    this.elevateLines()
  }

  /** Raise barrelman's overlay lines, and the stations on them, onto the decks and into the tunnels while those are drawn, including any added since. */
  private elevateLines() {
    const map = this.mapInstance
    const active = !!this.deckLayer
    for (const id of map.getLayersOrder()) {
      const layer = map.getLayer(id)
      if (layer && raisesSymbol(layer) && !!map.getLayoutProperty(id, HEIGHT_PROPERTY) !== active) {
        map.setLayoutProperty(id, HEIGHT_PROPERTY, active ? (STATION_HEIGHT as any) : undefined)
        map.setLayoutProperty(id, ANCHOR_PROPERTY, active ? (STATION_ANCHOR as any) : undefined)
      }
      if (!layer || !elevatesLine(layer)) continue
      if (!!map.getLayoutProperty(id, PROFILE_PROPERTY as any) === active) continue
      map.setLayoutProperty(id, PROFILE_PROPERTY as any, active ? ELEVATION_PROFILE : undefined)
      if (seesThrough(layer)) map.setPaintProperty(id, OCCLUSION_PROPERTY as any, active ? 0 : undefined)
      if (holdsWidth(layer)) map.setPaintProperty(id, PITCH_PROPERTY as any, active ? 'viewport' : undefined)
    }
  }

  /** Mute the flat tunnels under the tunnel layer, including any layer added since it was drawn. */
  private muteFlatTunnels() {
    const map = this.mapInstance
    if (!this.tunnelLayer) {
      for (const [id, value] of this.mutedTunnels) if (map.getLayer(id)) map.setPaintProperty(id, 'line-opacity', value as any)
      this.mutedTunnels.clear()
      this.tunnelChecked.clear()
      return
    }
    // A layer that has left the style is judged afresh if it comes back.
    for (const id of this.tunnelChecked) {
      if (map.getLayer(id)) continue
      this.tunnelChecked.delete(id)
      this.mutedTunnels.delete(id)
    }
    // Runs on every styledata, so each layer is judged once, from its own spec
    // rather than a serialisation of the whole style.
    for (const id of map.getLayersOrder()) {
      if (this.tunnelChecked.has(id)) continue
      this.tunnelChecked.add(id)
      const style = map.getLayer(id)
      // Drawn at their depth instead.
      if (style?.type !== 'line' || elevatesLine(style)) continue
      const layer = style.serialize()
      if (!isFlatTunnel(layer as any)) continue
      const value = map.getPaintProperty(id, 'line-opacity')
      this.mutedTunnels.set(id, value)
      map.setPaintProperty(id, 'line-opacity', mutedTunnelOpacity(value, layer as any) as any)
    }
  }

  protected override terrainSource() {
    return terrainSource(true)
  }

  protected override terrainSpec() {
    return { ...super.terrainSpec(), shading: TERRAIN_SHADING }
  }

  override setMap3dTerrain(value: boolean) {
    this.terrainOn = value
    super.setMap3dTerrain(value)
    this.applyDecks()
  }

  override setBuildingShade(value: boolean) {
    this.buildingShade = value
    this.applyBuildingShade()
  }

  override setPlantDay(day: number | null) {
    this.plantDay = day
    this.applyYear()
  }

  override setSeasons(value: boolean) {
    this.seasons = value
    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    this.objectLayer?.setFlavor(objectPalette(flavor), seasonRamps(flavor, value))
    this.applyYear()
  }

  private applyYear() {
    this.objectLayer?.setYear(this.plantYear())
    this.applyGround()
  }

  /** Grass, cemeteries and woods in the plants' season, or the style's own green with seasons off; woods turn to soil under the 3D forest. */
  private applyGround() {
    const map = this.mapInstance
    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    const year = this.plantYear()
    for (const layer of Object.keys(GROUND_LAYERS) as GroundLayer[]) {
      if (!map.getLayer(layer)) continue
      const style = this.options.mapStyle
      const color = this.seasons ? groundColor(layer, flavor, year, style) : baseGroundColor(layer, flavor, style)
      const key = `${color}|${this.map3dObjects}`
      if (this.groundPaint.get(layer) === key) continue
      this.groundPaint.set(layer, key)
      map.setPaintProperty(layer, 'fill-color', layer === WOOD_LAYER && this.map3dObjects ? forestFloorColor(color, flavor) : color)
    }
    // A landmark's lawns and trees turn with the park beside it.
    const key = `${flavor}|${this.options.mapStyle}|${this.seasons}|${year.toFixed(3)}`
    if (this.landmarkLayer && key !== this.landmarkSeason) {
      this.landmarkSeason = key
      this.landmarkLayer.setFlavor(this.landmarkFlavor(flavor))
    }
  }

  /** The season the landmarks' planting was last painted for; see `applyGround`. */
  private landmarkSeason = ''

  /** Where the plants' year stands: the chosen day, or today in the hemisphere in view; high summer with seasons off. */
  private plantYear(): number {
    if (!this.seasons) return MIDSUMMER
    return yearAt(this.plantDay ?? dayOfYear(new Date()), this.mapInstance.getCenter().lat)
  }

  override setShadowMode(mode: ShadowMode) {
    this.shadowMode = mode
    const shade = liveBuildingShade()
    if (!shade) return
    shade.visibility = pitch => shadowStrength(mode, pitch)
    this.mapInstance.triggerRepaint()
  }

  /**
   * Reconcile the shading with the two switches that gate it.
   *
   * Kept apart from the setters because both of them feed it and each has to
   * leave the other's preference alone — turning 3D buildings off and back on
   * must not silently clear the shading, which is what happens if the two share
   * a single flag. Flat buildings get no shading: there is nothing to light.
   */
  private applyBuildingShade() {
    const buildingLayerId = layerGroups.building3d
    if (!this.mapInstance.getLayer(buildingLayerId)) return

    const active = this.buildingShade && this.map3dBuildings
    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    if (active) {
      const key = `${flavor}|${this.options.mapStyle}`
      if (!liveBuildingShade() || this.shadeKey !== key) {
        const shade = createBuildingShade(this.mapInstance, flavor, this.mapInstance.getLayer(buildingLayerId)?.minzoom, themeShading(this.options.mapStyle, flavor))
        this.shadeKey = key
        shade.opacity = this.buildingOpacity
        this.shadowAlphaAtNoon = undefined
        this.setShadowMode(this.shadowMode)
      }
      // The shading outlives a style, and reads the sun from the style's light: a new style needs it set again.
      this.updateSunShadow()
    } else if (liveBuildingShade()) {
      removeBuildingShade(this.mapInstance)
    }
    this.mapInstance.setPaintProperty(buildingLayerId, 'fill-extrusion-opacity', this.buildingOpacity)
  }

  private shadeKey?: string

  /**
   * Point the shadows where the real sun is, for wherever the map is looking.
   *
   * Direction and length both come from the sun's actual position, so a map of
   * Manhattan in the afternoon throws its shadows east and long, and the same
   * view at noon throws them short — and a city in the other hemisphere throws
   * them the other way entirely. After sunset the moon, or the sky's glow when
   * it is down, takes over with softer shadows; see `castShadow`.
   *
   * Recomputed on `moveend` rather than per frame: the sun moves a quarter of a
   * degree a minute, and the answer only depends on where the map is and what
   * time it is. The interval covers a map left open, which is the only way the
   * time can change without the camera moving.
   */
  private updateSunShadow() {
    const layer = liveBuildingShade()

    const { lng, lat } = this.mapInstance.getCenter()
    const sun = castShadow(new Date(), lat, lng)

    if (!layer) return

    layer.shadowOffset = sun.offset
    layer.heightScale = sun.heightScale
    // Hold the tuned darkness as the daylight maximum rather than overwriting
    // it, so the settings panel and the flavor still have the final say.
    this.shadowAlphaAtNoon ??= layer.shadowAlpha
    layer.shadowAlpha = this.shadowAlphaAtNoon * sun.strength

    this.mapInstance.setLight(shadeLight(sun.offset, sun.altitude))
    this.mapInstance.triggerRepaint()
  }

  private shadowAlphaAtNoon?: number
  private sunTimer?: ReturnType<typeof setInterval>

  /**
   * The basemap's own transit POIs, hidden while the transit layer group draws
   * its stops over the top.
   *
   * Two sources of stops for the same station is one too many: the basemap's
   * come from OpenStreetMap and the overlay's from the GTFS feeds, they rarely
   * sit at exactly the same coordinate, and the pair collide into a smear of
   * near-duplicate labels. The overlay's are the better data when it is on —
   * they know the routes — so the basemap's stand down.
   *
   * Done with a filter rather than by hiding the layers, because they carry
   * every other POI too. The layer's own filter is kept so the extra clause can
   * be added and removed without having to rebuild it.
   */
  setBasemapTransitPoisVisible(visible: boolean) {
    this.transitPoisHidden = !visible
    for (const id of layerGroups.poi) this.applyBasemapFilter(id)
  }

  /**
   * Hidden by filter rather than `visibility: none`: MapLibre slices overzoomed tiles down
   * to the source layers that visible layers read, so a group shown again stays empty there.
   */
  private setLayerGroupVisibility(group: string, layerIds: string[], visible: boolean) {
    for (const id of layerIds) {
      if (!this.mapInstance.getLayer(id)) continue
      const hiders = this.basemapHiders.get(id) ?? new Set<string>()
      if (visible) {
        hiders.delete(group)
        this.mapInstance.setLayoutProperty(id, 'visibility', 'visible')
      } else {
        hiders.add(group)
      }
      this.basemapHiders.set(id, hiders)
      this.applyBasemapFilter(id)
    }
  }

  /** The style's own filter for a layer, plus whichever of ours currently apply to it. */
  private applyBasemapFilter(id: string) {
    const layer = this.mapInstance.getLayer(id)
    if (!layer) return
    if (!this.baseFilters.has(id)) {
      this.baseFilters.set(id, this.mapInstance.getFilter(id) ?? null)
    }
    const filter = combineFilters([
        this.baseFilters.get(id),
        this.transitPoisHidden && layerGroups.poi.includes(id) && ['!', isTransitPoi()],
        // An unnamed recycling point is a street container, drawn as a 3D bin
        // from the zoom furniture appears, and bins carry no badge. A named
        // one is a recycling centre: it keeps its badge and gets no bin.
        this.map3dObjects && layerGroups.poi.includes(id) && [
          'step', ['zoom'], true,
          FURNITURE_OBJECTS.minzoom,
          ['!', ['all', ['==', ['get', 'subclass'], 'recycling'], ['!', ['has', 'name']]]],
        ],
        this.basemapHiders.get(id)?.size && NEVER_MATCH,
      ])
    // Validating a filter serialises the whole style; these are built here and known good.
    this.mapInstance.setFilter(id, filter, { validate: false })
  }

  /** A new style brings its own filters, so ours are rebuilt on top of them. */
  private reapplyBasemapFilters() {
    this.baseFilters.clear()
    const ids = new Set([...this.basemapHiders.keys(), ...layerGroups.poi])
    for (const id of ids) this.applyBasemapFilter(id)
  }

  /** Each layer's filter as the style defined it. */
  private baseFilters = new Map<string, unknown>()
  /** The groups currently hiding each basemap layer. */
  private basemapHiders = new Map<string, Set<string>>()
  private transitPoisHidden = false

  private styleOptions(tileServerUrl: string) {
    const theme = this.options.theme === 'dark' ? 'dark' : 'light'
    return {
      tileServerUrl,
      theme: theme as 'light' | 'dark',
      mapStyle: this.options.mapStyle,
      poiStyle: this.poiStyle(),
      hdRoads: this.hdRoads(),
      categoryColors: this.categoryColors(theme),
      decks: this.decksWanted() && this.terrainOn,
    }
  }

  setMapTheme(theme: MapTheme) {
    if (this.options.theme === theme) return
    this.options.theme = theme
    if (!this.restyle()) this.reloadStyle()
  }

  /**
   * Repaint the live style as the current options would build it, keeping its
   * tiles and 3D layers. False when the new style needs more than property
   * writes, or the old one has not finished loading.
   */
  private restyle(): boolean {
    const map = this.mapInstance
    const from = this.builtStyle
    if (!from || !map.style?._loaded) return false
    const to = this.buildCurrentStyle()
    const changes = styleChanges(from, to)
    if (!changes) return false

    // The faded values were saved in the old theme's colours.
    const basement = this.fadedSurface.size > 0
    if (basement) this.fadeSurface(false)
    for (const change of changes.properties) {
      if (!map.getLayer(change.layer)) continue
      this.applyChange(change)
      const raised = raisedLayerId(change.layer)
      if (map.getLayer(raised)) this.applyChange({ ...change, layer: raised })
    }
    if (changes.sky) map.setSky(changes.sky.value as any)
    if (basement) this.fadeSurface(true)

    const flavor = this.options.theme === 'dark' ? 'dark' : 'light'
    this.groundPaint.clear()
    this.applyGround()
    this.applyBuildingShade()
    this.objectLayer?.setFlavor(objectPalette(flavor), seasonRamps(flavor, this.seasons))
    this.landmarkLayer?.setFlavor(this.landmarkFlavor(flavor))
    this.deckLayer?.setPalette(this.deckPalette(flavor))
    this.tunnelLayer?.setPalette(deckPalette(flavor, this.options.mapStyle))
    this.indoorFlights?.restyle()
    this.chartPaper?.restyle()
    for (const { layer } of [...this.overlays.values()]) this.restyleLayer(layer)
    map.triggerRepaint()
    mapEventBus.emit('restyle', map)
    return true
  }

  setBasemap(basemap: Basemap) {
    this.currentBasemap = basemap ?? 'standard'
    this.reloadStyle()
  }

  override setSatelliteImagery(stack: readonly ImagerySource[]) {
    if (JSON.stringify(stack) === JSON.stringify(this.imagery)) return
    const hadMesh = this.labelsOnMesh()
    this.imagery = stack
    if (this.currentBasemap === 'standard' || this.roadsOnly()) return
    // The mesh brings the decks' source into the style with it.
    if (this.mapInstance.isStyleLoaded() && hadMesh === this.labelsOnMesh()) {
      this.swapImagery()
      void this.applyPhotorealistic()
    } else this.reloadStyle()
  }

  /**
   * Draw the stack's 3D tiles over its rasters and under the labels, or stop.
   * The renderer is loaded on first use; most maps never need it.
   */
  private async applyPhotorealistic() {
    const map = this.mapInstance
    const wanted = this.currentBasemap === 'standard' || this.roadsOnly() ? undefined : photorealisticSource(this.imagery)
    const url = wanted?.kind === '3d-tiles' ? wanted.url : null
    if (this.photorealistic?.url === url) return
    if (this.photorealistic && map.getLayer(this.photorealistic.layer.id)) map.removeLayer(this.photorealistic.layer.id)
    this.photorealistic = null
    if (!url) return

    const style = map.style
    const { PhotorealisticLayer } = await import('@/lib/imagery/photorealistic-layer')
    if (map.style !== style || this.photorealistic) return
    const layer = new PhotorealisticLayer({
      url,
      groundAt: (lng, lat) => this.groundHeight(lng, lat) ?? 0,
      onCredits: credits => mapEventBus.emit('imagery:credits', credits),
      auth: apiFetchAuth,
    })
    this.photorealistic = { url, layer }
    map.addLayer(layer, firstAboveImagery(map))
  }

  /**
   * Trees, furniture, landmarks and raised decks belong to the drawn map. Over
   * aerial imagery they stand on top of the photographed ones, and Google's
   * mesh already holds them all.
   */
  private objectsShown() {
    return this.map3dObjects && this.currentBasemap === 'standard'
  }

  /** Hybrid's names over Google's mesh, which raise onto its bridges from decks loaded but left undrawn. */
  private labelsOnMesh() {
    return this.currentBasemap === 'hybrid' && !this.roadsOnly() && !!photorealisticSource(this.imagery)
  }

  private decksWanted() {
    return this.objectsShown() || this.labelsOnMesh()
  }

  /** Replace the imagery under the rest of the style, which a full reload would rebuild for nothing. */
  private swapImagery() {
    const map = this.mapInstance
    const style = map.getStyle()
    for (const { id } of style.layers) if (isImageryStyleId(id)) map.removeLayer(id)
    for (const id of Object.keys(style.sources)) if (isImageryStyleId(id)) map.removeSource(id)
    const beneath = map.getStyle().layers[0]?.id
    const { sources, layers } = imageryStyle(this.imagery)
    for (const [id, source] of Object.entries(sources)) map.addSource(id, source)
    for (const layer of layers) map.addLayer(layer, beneath)
  }

  setMapStyle(styleId: MapStyleId) {
    this.options.mapStyle = styleId
    this.deckLayer?.setPalette(this.deckPalette(this.options.theme === 'dark' ? 'dark' : 'light'))
    this.reloadStyle()
  }

  /**
   * Flat or round. MapLibre animates between the two in place, so unlike a
   * theme or basemap change this needs no style rebuild — `buildCurrentStyle`
   * carries the setting only so a later rebuild does not undo it.
   */
  override setMapProjection(projection: MapProjection) {
    this.options.projection = projection
    this.mapInstance.setProjection({ type: maplibreProjection(projection) })
    // The plan-view camera depends on which of the two is being drawn, and
    // this switch goes through neither pitch nor style load.
    this.updateCameraProjection()
  }

  /**
   * Swap the map style and fire style.load so downstream services can
   * re-register their custom layers.
   *
   * CRITICAL: we pass `{ diff: false }` to force a full style replacement.
   * MapLibre's default diff mode compares the old style against the new one
   * and issues `removeLayer`/`removeSource` operations for anything that
   * isn't in the new style — which silently wipes every layer we added
   * manually (bicycle, transit, mapillary, …) without firing `style.load`.
   * With `diff: false` a brand-new Style is created, which reliably fires
   * `style.load` and lets our re-registration pipeline run.
   */
  /**
   * POI tints for the basemap, taken from the same server-synced palette the
   * search results use — so a café pinned by a search and the same café drawn
   * by the basemap are the same colour.
   */
  private categoryColors(theme: 'light' | 'dark') {
    return useCategoryPaletteStore().categoryColors(theme === 'dark')
  }

  /**
   * Which POI treatment to draw. Read at style-build time rather than held on
   * `options`, so a change to the setting takes effect on the next reload
   * without having to be threaded through the strategy's constructor.
   */
  private poiStyle(): PoiStyleId {
    return useMapStore().settings.poiStyle ?? 'badge'
  }

  /** The value the current style was built with; see `setHdRoads`. */
  private builtHdRoads?: boolean

  private hdRoads(): boolean {
    this.builtHdRoads = useMapStore().hdRoads
    return this.builtHdRoads
  }

  /** Lane geometry is baked into the style, so a change rebuilds it. */
  override setHdRoads(value: boolean) {
    if (this.builtHdRoads === undefined || this.builtHdRoads === value) return
    this.reloadStyle()
  }

  /** The value the current style was built with; see `setRoadsOnly`. */
  private builtRoadsOnly?: boolean

  private roadsOnly(): boolean {
    this.builtRoadsOnly = usePowerStore().saver === 'extreme'
    return this.builtRoadsOnly
  }

  private budgetFrameMs = 0
  private pacedFrameMs = 0
  private applyFrameCap() {
    this.frameCap?.set(Math.max(this.budgetFrameMs, this.pacedFrameMs))
  }

  override paceFrames(ms: number) {
    this.pacedFrameMs = ms
    this.applyFrameCap()
  }

  override paceLabels(ms: number | null) {
    if (this.mapInstance.getPlacementInterval() !== ms) this.mapInstance.setPlacementInterval(ms)
  }

  override setRenderBudget(budget: MapRenderBudget) {
    this.budgetFrameMs = budget.minFrameMs
    this.applyFrameCap()
    const ratio = Math.min(window.devicePixelRatio || 1, budget.maxPixelRatio)
    if (ratio !== this.mapInstance.getPixelRatio()) this.mapInstance.setPixelRatio(ratio)
  }

  override setRoadsOnly(value: boolean) {
    if (this.builtRoadsOnly === undefined || this.builtRoadsOnly === value) return
    this.reloadStyle()
  }

  /**
   * Whether a sphere is on screen — which is not the same question as whether
   * the globe projection is selected. MapLibre eases the globe into Mercator
   * as you zoom in, so a globe map is flat by the time a building is drawn,
   * and the plan view's flattening has to come back with it.
   *
   * Derived from zoom rather than read off the transform, which holds the same
   * answer in `isGlobeRendering`: the transform's copy is written during
   * render, from a zoom-dependent style property evaluated for the frame about
   * to be drawn. Every caller here runs from an event handler — before that
   * frame — so it would read the previous answer, and a zoom that ended on the
   * far side of the boundary would never be reconsidered, because the events
   * stop with the gesture. See `GLOBE_FLATTENS_AT`.
   */
  override isGlobeRendering(): boolean {
    return (
      this.options.projection === MapProjection.GLOBE &&
      this.mapInstance.getZoom() < GLOBE_FLATTENS_AT
    )
  }

  /** The sphere reads as an object only well below the zoom at which the
   *  render path goes flat — the same place Mapbox flattens outright. */
  override isSphereVisible(): boolean {
    return (
      this.options.projection === MapProjection.GLOBE &&
      this.mapInstance.getZoom() < SPHERE_READS_AS_OBJECT
    )
  }

  /**
   * MapLibre has no orthographic camera — `setVerticalFieldOfView` is the same
   * trick behind a nicer name — so this narrows the field of view instead. A
   * perspective frustum approaches an orthographic box as the FOV approaches
   * zero and the camera retreats to compensate, which MapLibre does implicitly
   * — 0.5° puts the camera ~115 screen heights out and flattens the walls away
   * entirely. It is an approximation, not a true orthographic matrix, but at
   * this angle the two are indistinguishable.
   *
   * What it does not fix on its own is depth: the retreating camera drags the
   * far plane out with it while MapLibre holds the near plane where it is, so
   * the clip planes have to be closed back in by hand. See `ORTHO_NEAR`.
   *
   * Applied only when the map is perfectly flat on, and only when it is flat
   * at all. Any pitch, however slight, gets the real perspective camera back —
   * the flattening is meant for the plan view, and a near-zero FOV on a tilted
   * map would rob it of the depth that makes the tilt worth having. The globe
   * gets it back for a blunter reason: retreating the camera a hundred screen
   * heights from a sphere leaves the sphere a speck.
   */
  override updateCameraProjection() {
    const current = this.mapInstance.getVerticalFieldOfView()
    if (this.defaultFov === undefined) this.defaultFov = current

    // Not `=== 0`: an eased pitch animation can settle a hair off zero, and
    // the view is still flat on at a thousandth of a degree.
    const topDown =
      !this.isGlobeRendering() &&
      Math.abs(this.mapInstance.getPitch()) < TOP_DOWN_EPSILON
    this.updateRoofEdge()
    const wanted = topDown ? ORTHO_FOV : this.defaultFov
    // `pitch` fires continuously through a gesture; setting the field of view
    // recomputes every matrix, so only touch it when the answer changes.
    if (Math.abs(current - wanted) >= 0.001) this.mapInstance.setVerticalFieldOfView(wanted)
    // After the FOV, never before: the clip planes are scaled by the camera
    // distance the FOV decides.
    this.updateClipPlanes(topDown)
  }

  /** Close the clip planes around the map in the plan view, and hand them back to MapLibre in every other view. */
  private updateClipPlanes(topDown: boolean) {
    const map = this.mapInstance
    if (!topDown) {
      map.setNearFarZ(null)
      return
    }
    const fov = (map.getVerticalFieldOfView() * Math.PI) / 180
    const distance = map.getContainer().clientHeight / 2 / Math.tan(fov / 2)
    map.setNearFarZ({ nearZ: distance * ORTHO_NEAR, farZ: distance * ORTHO_FAR })
  }

  /**
   * Fade the footprint outline in as the camera flattens.
   *
   * The shader's roofline edge lives on the top of each wall, which disappears
   * along with the walls in a plan view. The footprint is the same line seen
   * from above — but only while the camera is orthographic, since a tilted
   * camera separates the two and the outline slides off onto the ground. So it
   * is tied to pitch, arriving over the last few degrees before flat rather
   * than snapping on, and there is no `["pitch"]` expression to do it in the
   * style.
   */
  private updateRoofEdge() {
    if (!this.mapInstance.getLayer(BUILDING_ROOF_EDGE_LAYER)) return
    const pitch = Math.abs(this.mapInstance.getPitch())
    // Runs on every pitch AND zoom event; quantize and skip the no-op writes
    // so a flat-on pan doesn't re-set the same opacity all gesture long.
    const opacity =
      Math.round((1 - Math.min(pitch / ROOF_EDGE_FADE_PITCH, 1)) * 100) / 100
    if (opacity === this.lastRoofEdgeOpacity) return
    this.lastRoofEdgeOpacity = opacity
    this.mapInstance.setPaintProperty(BUILDING_ROOF_EDGE_LAYER, 'line-opacity', opacity)
  }

  private lastRoofEdgeOpacity = -1

  private defaultFov?: number

  private reloadStyle() {
    // The rebuilt style carries the layer's default opacity again.
    this.lastRoofEdgeOpacity = -1
    this.mapInstance.setStyle(this.buildCurrentStyle(), { diff: false })
  }

  /** The style the map was last handed, which `restyle` diffs against. */
  private builtStyle?: StyleSpecification

  private buildCurrentStyle(): StyleSpecification {
    if (!this.tileServerUrl) {
      return { version: 8, sources: {}, layers: [] } as StyleSpecification
    }
    const styleOpts = this.styleOptions(this.tileServerUrl)

    const style = (() => {
      if (this.roadsOnly()) return buildRoadsOnlyStyle(styleOpts)
      switch (this.currentBasemap) {
        case 'satellite':
          return buildSatelliteStyle({ ...styleOpts, hybrid: false, imagery: this.imagery })
        case 'hybrid':
          return buildSatelliteStyle({ ...styleOpts, hybrid: true, imagery: this.imagery, deckSource: this.labelsOnMesh() })
        default:
          return buildMapStyle(styleOpts)
      }
    })()

    // MapLibre reads the projection off the style, so it has to be carried on
    // every rebuild — a theme or basemap switch would otherwise drop a globe
    // back to Mercator, and the initial style is where the setting first
    // reaches the map at all.
    this.builtStyle = { ...style, projection: { type: maplibreProjection(this.options.projection) } }
    return this.builtStyle
  }

  setMapLanguage(locale: string): boolean {
    // TODO: Implement
    return false // MapLibre doesn't require reinitialization
  }



  addSource(sourceId: string, source: any) {
    try {
      // Remove existing source if it exists to prevent conflicts
      if (this.mapInstance.getSource(sourceId)) {
        this.mapInstance.removeSource(sourceId)
      }
      this.mapInstance.addSource(sourceId, source)
      console.log(`Added source: ${sourceId}`)
    } catch (error) {
      console.error(`Failed to add source ${sourceId}:`, error)
      throw error
    }
  }

  private toMaplibreConfiguration(layer: Layer): any {
    return (mapboxLayerToMaplibreLayer(applyThemedStreetViewStyling(layer), this.options.theme === MapTheme.DARK) as any).configuration
  }

  /** Each overlay as `addLayer` drew it, so a theme switch can repaint it without a style reload. */
  private overlays = new Map<string, { layer: Layer; type: string; paint?: Record<string, unknown>; layout?: Record<string, unknown> }>()

  override restyleLayer(layer: Layer) {
    const configuration = this.toMaplibreConfiguration(layer)
    const drawn = this.overlays.get(configuration.id)
    if (!drawn || this.mapInstance.getLayer(configuration.id)?.type !== drawn.type) return
    for (const change of layerChanges({ id: configuration.id, ...drawn }, configuration)) this.applyChange(change)
    this.overlays.set(configuration.id, { layer, type: drawn.type, paint: configuration.paint, layout: configuration.layout })
  }

  private applyChange({ layer, kind, name, value }: PropertyChange) {
    if (kind === 'paint') this.mapInstance.setPaintProperty(layer, name as PaintProperty, value as any, { validate: false })
    else this.mapInstance.setLayoutProperty(layer, name as any, value, { validate: false })
  }

  addLayer(layer: Layer, overwrite: boolean = false) {
    const configuration = this.toMaplibreConfiguration(layer)

    if (typeof configuration.source === 'object') {
      const { id: sourceId, ...sourceOptions } = configuration.source
      delete sourceOptions.generateId
      const existingSource = this.mapInstance.getSource(sourceId)

      if (existingSource) {
        if (overwrite) {
          this.mapInstance.removeSource(sourceId)
          this.mapInstance.addSource(sourceId, sourceOptions as any)
        }
      } else {
        this.mapInstance.addSource(sourceId, sourceOptions as any)
      }
      configuration.source = sourceId
    }

    if (typeof configuration.source === 'string') {
      const sourceExists = this.mapInstance.getSource(configuration.source)
      if (!sourceExists) {
        return
      }
    }

    const existingLayer = this.mapInstance.getLayer(configuration.id)
    if (existingLayer && overwrite) {
      this.mapInstance.removeLayer(configuration.id)
    }
    if (!existingLayer || overwrite) {
      try {
        // MapLibre has no slots, so the one we honour is resolved to an anchor
        // here; see `layer-slots.ts`. Without it every overlay lands on top of
        // the whole style, labels included.
        const { slot, ...spec } = configuration as any
        const before = slotBeforeId(this.mapInstance.getStyle()?.layers ?? [], slot)
        this.mapInstance.addLayer(
          {
            ...spec,
            layout: {
              ...configuration.layout,
              visibility: layer.visible ? 'visible' : 'none',
            },
          },
          before && this.mapInstance.getLayer(before) ? before : undefined,
        )
        this.overlays.set(configuration.id, { layer, type: configuration.type, paint: configuration.paint, layout: configuration.layout })
        if (layer.type === LayerType.STREET_VIEW) {
          this.streetViewLayerIds.add(configuration.id)
        }
      } catch (error) {
        console.error(`Failed to add layer '${configuration.id}':`, error)
      }
    }
  }

  // TODO: Use maplibre Layer['configuration']['id']
  removeLayer(layerId: string) {
    this.overlays.delete(layerId)
    if (this.mapInstance.getLayer(layerId)) {
      this.mapInstance.removeLayer(layerId)
    }
  }

  // TODO: Use maplibre Layer['configuration']['id']
  toggleLayerVisibility(layerId: string, visible: boolean) {
    // Check if layer exists before trying to toggle visibility
    if (!this.mapInstance.getLayer(layerId)) {
      console.warn(
        `Cannot toggle visibility: layer '${layerId}' does not exist in map`,
      )
      return
    }

    this.mapInstance.setLayoutProperty(
      layerId,
      'visibility',
      visible ? 'visible' : 'none',
    )
  }




  locate() {
    this.geolocateControl.trigger()
  }

  destroy() {
    this.poiElevation?.detach()
    this.bridgeLabels?.detach()
    this.golfPins?.detach()
    this.indoor?.detach()
    this.campusLabels?.detach()
    this.chartPaper?.detach()
    this.indoorTerrain?.detach()
    this.indoorFlights?.detach()
    try {
      this.destroyPoiClickHandling()
      this.poiHandlerCleanup?.()
      this.poiHandlerCleanup = null
      this.unwatchTheme?.()
      this.frameCap?.dispose()
      if (this.sunTimer) clearInterval(this.sunTimer)
      if (liveBuildingShade()) removeBuildingShade(this.mapInstance)

      // Remove the map instance
      if (this.mapInstance) {
        // Check if the map's canvas still exists before removing
        // This prevents errors when the DOM has already been cleaned up
        const canvas = this.mapInstance.getCanvas()
        if (canvas && canvas.parentElement) {
          this.mapInstance.remove()
        }
      }
    } catch (error) {
      // Silently catch errors during cleanup to prevent console spam
      // The map instance may already be partially destroyed
      console.debug('Map cleanup error (non-critical):', error)
    }
  }

  addMarker(id: string, lngLat: LngLat) {
    this.removeMarker(id) // Remove existing marker if any
    const marker = new Marker({ color: this.selectedMarkerColor() })
      .setLngLat(lngLat as LngLatLike)
      .addTo(this.mapInstance)
    this.markers.set(id, marker)
  }

  addVueMarker(
    id: string,
    lngLat: LngLat,
    component: Component,
    props: Record<string, any> = {},
    zIndex?: number,
    dragOptions?: {
      onDragEnd: (lngLat: LngLat) => void
      onDrag?: (lngLat: LngLat) => void
    },
  ) {
    super.addVueMarker(id, lngLat, component, props, zIndex, dragOptions)
    this.removeMarker(id)

    const element = createVueMarkerElement(component, props)
    const draggable = !!dragOptions

    const marker = new Marker({
      element,
      anchor: 'center',
      ...(draggable && { draggable: true }),
    })
      .setLngLat(lngLat as LngLatLike)
      .addTo(this.mapInstance)

    if (zIndex !== undefined) {
      const markerElement = marker.getElement()
      if (markerElement) {
        markerElement.style.zIndex = String(zIndex)
      }
    }

    if (draggable && dragOptions) {
      const el = marker.getElement()
      if (el) {
        el.style.cursor = 'move'
      }
      if (dragOptions.onDrag) {
        marker.on('drag', () => {
          const pos = marker.getLngLat()
          dragOptions.onDrag!({ lng: pos.lng, lat: pos.lat })
        })
      }
      marker.on('dragend', () => {
        const pos = marker.getLngLat()
        dragOptions.onDragEnd({ lng: pos.lng, lat: pos.lat })
      })
    }

    this.markers.set(id, marker)
  }

  // Note: Waypoint markers are handled by base MapStrategy class





  /**
   * POI interaction.
   *
   * Both hover and click handlers are registered once and persist
   * across setStyle() calls. MapLibre's per-layer delegates (mouseenter,
   * mouseleave, click) internally use mousemove + queryRenderedFeatures
   * and call getLayer() on each event to filter to existing layers.
   * This means they automatically adapt when the style changes —
   * old layer IDs return nothing from getLayer() and are skipped,
   * new layer IDs are picked up as soon as they exist.
   *
   * We register delegates for ALL known POI layer IDs across all
   * styles. Only the ones present in the current style will fire.
   */
  private setupPoiHandlers() {
    if (this.poiHandlerCleanup) return
    if (!this.tileServerUrl) return

    // The minimal variant omits some of these; getLayer() returns nothing for
    // the absent ones and the delegate simply never fires.
    const allPoiLayerIds = layerGroups.poi

    const canvas = this.mapInstance.getCanvas()
    let hoverCount = 0

    // Hover cursors defer to a tool that owns the pointer: a drawing tool
    // sets its own for the whole map, and letting a POI hover flip it meant
    // the crosshair vanished whenever you crossed a label.
    const onEnter = () => {
      if (
        hoverCount++ === 0
        && !useMapToolsStore().rawClickCapture
        && mapPoiClickPolicy.enabled
      ) {
        canvas.style.cursor = 'pointer'
      }
    }
    const onLeave = () => {
      hoverCount = Math.max(0, hoverCount - 1)
      if (
        hoverCount === 0
        && !useMapToolsStore().rawClickCapture
      ) {
        canvas.style.cursor = ''
      }
    }

    const handleClick = (layerEvent: any) => {
      // Anything placing geometry needs the raw click, at the coordinates the
      // user actually clicked — see `rawClickCapture`.
      const mapTools = useMapToolsStore()
      if (mapTools.activeTool === 'measure' || mapTools.rawClickCapture) return

      const feature = layerEvent.features?.[0]
      if (!feature?.id) return

      const { osmId, poiType } = parsePlanetilerOsmId(feature.id)
      if (poiType === 'unknown') return

      const poiName = feature.properties?.name
      const data = {
        lngLat: layerEvent.lngLat,
        point: layerEvent.point,
        poi: {
          osmId,
          poiType,
          name: typeof poiName === 'string' ? poiName : undefined,
        },
      }
      this.dispatchPoiClick(
        layerEvent,
        () => mapEventBus.emit('click', data),
        () => mapEventBus.emit('poi:preview', { poi: data.poi }),
      )
    }

    for (const id of allPoiLayerIds) {
      this.mapInstance.on('mouseenter', id, onEnter)
      this.mapInstance.on('mouseleave', id, onLeave)
      this.mapInstance.on('click', id, handleClick)
    }

    this.poiHandlerCleanup = () => {
      for (const id of allPoiLayerIds) {
        this.mapInstance.off('mouseenter', id, onEnter)
        this.mapInstance.off('mouseleave', id, onLeave)
        this.mapInstance.off('click', id, handleClick)
      }
      if (!useMapToolsStore().rawClickCapture) canvas.style.cursor = ''
    }
  }

  private updateStreetViewColors() {
    for (const id of this.streetViewLayerIds) {
      const layer = this.mapInstance.getLayer(id) as any
      if (!layer) continue
      const type = (layer as any).type
      if (type === 'circle') {
        const paint = buildStreetViewPaint({ type: 'circle' })
        this.mapInstance.setPaintProperty(
          id,
          'circle-color',
          paint['circle-color'],
        )
        this.mapInstance.setPaintProperty(
          id,
          'circle-stroke-color',
          paint['circle-stroke-color'],
        )
        this.mapInstance.setPaintProperty(
          id,
          'circle-opacity',
          paint['circle-opacity'],
        )
        this.mapInstance.setPaintProperty(
          id,
          'circle-stroke-opacity',
          paint['circle-stroke-opacity'],
        )
      }
      if (type === 'line') {
        const paint = buildStreetViewPaint({ type: 'line' })
        this.mapInstance.setPaintProperty(id, 'line-color', paint['line-color'])
        this.mapInstance.setPaintProperty(
          id,
          'line-opacity',
          paint['line-opacity'],
        )
      }
    }
  }

  // Note: Instruction point markers are now handled by base MapStrategy class
}
