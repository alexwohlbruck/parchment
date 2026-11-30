import { LngLatLike, Map as MapboxMap, LngLat as MapboxLngLat } from 'mapbox-gl'
import { Map as MaplibreMap } from 'maplibre-gl'
import { Icon } from '@/types/app.types'
import { Image, PointOfView } from 'mapillary-js'
import { Place } from '@/types/place.types'
import type { IndoorFocus } from '@/lib/indoor/indoor-venue'

// TODO: Use types from official libs
// import { LayerSpecification, VectorSourceSpecification } from 'mapbox-gl'

export const BASEMAPS = ['standard', 'satellite', 'hybrid'] as const
export type Basemap = (typeof BASEMAPS)[number]
/** Basemap style. Light/dark is driven by the app theme, not by this. */
export const MAP_STYLE_IDS = ['charlotte', 'chart', 'cupertino', 'mountain-view'] as const
export type BuiltinMapStyleId = (typeof MAP_STYLE_IDS)[number]
/** One of the user's own styles, by its saved id. */
export type CustomMapStyleId = `custom:${string}`
export type MapStyleId = BuiltinMapStyleId | CustomMapStyleId

export const customMapStyleId = (id: string): CustomMapStyleId => `custom:${id}`
export const isCustomMapStyleId = (value: unknown): value is CustomMapStyleId =>
  typeof value === 'string' && value.startsWith('custom:') && value.length > 'custom:'.length
export const isMapStyleId = (value: unknown): value is MapStyleId =>
  MAP_STYLE_IDS.includes(value as BuiltinMapStyleId) || isCustomMapStyleId(value)

export const MAP_STYLE_NAMES: Record<BuiltinMapStyleId, string> = {
  charlotte: 'Charlotte',
  chart: 'Parchment',
  cupertino: 'Cupertino',
  'mountain-view': 'Mountain View',
}

/**
 * How points of interest are drawn on the basemap.
 *
 * `badge` — a category-coloured disc with the glyph knocked out, matching the
 * markers search results and saved places use.
 * `glyph` — a tinted glyph on a halo and nothing else, in MapTiler Streets'
 * own family palette.
 */
export type PoiStyleId = 'badge' | 'glyph'

export enum MapEngine {
  MAPBOX = 'mapbox',
  MAPLIBRE = 'maplibre',
}

export enum MapProjection {
  MERCATOR = 'mercator',
  GLOBE = 'globe',
  EQUIRECTANGULAR = 'equirectangular',
  NATURAL_EARTH = 'naturalEarth',
  WINKEL_TRIPEL = 'winkelTripel',
  ALBERS = 'albers',
  LAMBERT_CONFORMAL_CONIC = 'lambertConformalConic',
}

/**
 * Which projections each engine can actually draw.
 *
 * Mapbox has the whole list. MapLibre has two — a flat Mercator plane and a
 * sphere — and warns and falls back to Mercator when handed anything else, so
 * the Mapbox-only projections are kept out of its picker rather than offered
 * and quietly ignored.
 */
export const ENGINE_PROJECTIONS: Record<MapEngine, MapProjection[]> = {
  [MapEngine.MAPBOX]: Object.values(MapProjection),
  [MapEngine.MAPLIBRE]: [MapProjection.MERCATOR, MapProjection.GLOBE],
}

export enum MapTheme {
  LIGHT = 'light',
  DARK = 'dark',
}

export enum MapColorTheme {
  DEFAULT = 'default',
  FADED = 'faded',
  MONOCHROME = 'monochrome',
}

export enum LocateFlySpeed {
  INSTANT = 'instant',
  FAST = 'fast',
  NORMAL = 'normal',
  SLOW = 'slow',
}

export enum StartupLocation {
  LOCATE_ME = 'locateMe',
  LAST_VISITED = 'lastVisited',
  URL_PARAMS = 'urlParams',
}

export enum GridSnapMode {
  // Don't snap to city grids at all.
  OFF = 'off',
  // Snap only to the grid's upright (nearest-to-north) orientation.
  NORTH_UP = 'north-up',
  // Snap to any of the grid's four 90°-rotated orientations.
  ALL = 'all',
}

export enum ShadowMode {
  OFF = 'off',
  /** Only once the camera tilts away from the flat top-down view. */
  TILTED = 'tilted',
  ALWAYS = 'always',
}

export enum FloorNumbering {
  ZERO_BASED = 'zero-based',
  ONE_BASED = 'one-based',
}

export interface MapSettings {
  theme: MapTheme
  engine: MapEngine
  basemap: Basemap
  mapStyle: MapStyleId
  poiStyle: PoiStyleId
  camera?: MapCamera
  projection: MapProjection
  terrain3d: boolean
  /** Extrude the basemap's buildings. */
  buildings3d: boolean
  /**
   * Draw the scene's repeated objects — trees today, street furniture later —
   * as models rather than as the flat marks that stand in for them. Split from
   * `buildings3d`, which used to carry both.
   */
  objects3d: boolean
  /** Cast shadows and ground occlusion under 3D buildings and objects. MapLibre only. */
  shadows: ShadowMode
  /** A day of the year, 0-364, the seasons are pinned to instead of today; set only from the developer page. */
  plantDay: number | null
  /** Plants, grass and woods change through the year; off, they stay in high summer. MapLibre only. */
  seasons: boolean
  poiLabels: boolean
  roadLabels: boolean
  transitLabels: boolean
  placeLabels: boolean
  /** `null` until the user chooses; see `resolveHdRoads`. */
  hdRoads: boolean | null
  /**
   * Render indoor floor plans (airports, malls, stadiums) with a floor
   * selector. Mapbox Standard style only, and only from zoom 16.
   */
  indoorMaps: boolean
  /**
   * When true, snaps the map upright when a rotation ends close to north. This
   * is our own reimplementation — the engine's native `bearingSnap` is disabled
   * so the behavior can be toggled live (see map.service `snapRotation`).
   */
  northUpSnap: boolean
  /**
   * Snap map rotation to a known city street grid when near one: off, the
   * grid's upright orientation only, or any of its four 90° rotations.
   */
  gridSnapMode: GridSnapMode
  locateFlySpeed: LocateFlySpeed
  startupLocation: StartupLocation
  /** Imagery layer ids the satellite basemap draws, top first; each fills the gaps of those above. */
  satelliteImagery: string[]
}

export type MapCamera = {
  center: LngLatLike // TODO: Use standard LngLat
  zoom: number
  bearing: number
  pitch: number
  padding?: {
    top?: number
    bottom?: number
    left?: number
    right?: number
  } // Padding around the viewport edges when considering visible content
  duration?: number // Animation duration in ms (passed through to flyTo)
}

export type MapInstance = MapboxMap | MaplibreMap

export type LngLat = {
  lng: number
  lat: number
}

export type MapBounds = {
  north: number
  south: number
  east: number
  west: number
}

export type WaypointTimeMode = 'departAfter' | 'arriveBy'

export type WaypointTimeConstraint = {
  mode: WaypointTimeMode
  /** ISO 8601. Absent when the rider only asked to stay a while. */
  time?: string
  dwellTime?: number // minutes to spend at this stop
}

export type Waypoint = {
  lngLat: LngLat | null
  place?: Partial<Place> | null
  /** Per-waypoint time constraint (depart after / arrive by + optional dwell). */
  timeConstraint?: WaypointTimeConstraint | null
}

export type MapillaryImage = Image // TODO: Use custom type

export type MapEvents = {
  click: {
    lngLat: LngLat
    point: { x: number; y: number }
    poi?: {
      osmId: string
      poiType: 'node' | 'way' | 'relation'
      name?: string
    }
  }
  /** Emitted while a touch POI action waits for the double-tap window. */
  'poi:preview': {
    poi: {
      osmId: string
      poiType: 'node' | 'way' | 'relation'
      name?: string
    }
  }
  // TODO: Fold this into 'click' event
  'click:mapillary-image': {
    lngLat: LngLat
    point: { x: number; y: number }
    image?: MapillaryImage
  }
  load: MapInstance
  moveend: MapCamera
  move: MapCamera
  // Fired only when the user finishes a manual rotation gesture (not for
  // programmatic camera moves). Drives the north-up and city-grid snap.
  rotateend: MapCamera
  'style.load': MapInstance
  contextmenu: {
    lngLat: LngLat
    point: { x: number; y: number }
  }
  // TODO: Fold this into 'click' event
  'click:friend-marker': {
    friendHandle: string
  }
  'click:tracker-marker': {
    trackerId: string
  }
  indoor: IndoorFocus
  /** Credits the 3D imagery on screen requires, or null while none is drawn. */
  'imagery:credits': string | null
}

export enum SourceType {
  VECTOR = 'vector',
  RASTER = 'raster',
  RASTER_DEM = 'raster-dem',
  GEOJSON = 'geojson',
  IMAGE = 'image',
  VIDEO = 'video',
}

export type TileSource = {
  id: string
  type: SourceType
  url?: string
  tiles?: string[]
  tileSize?: number
  attribution?: string
  maxzoom?: number
  minzoom?: number
}

// TODO: Rename to MapboxLayerType
export enum MapboxLayerType {
  FILL = 'fill',
  LINE = 'line',
  SYMBOL = 'symbol',
  CIRCLE = 'circle',
  HEATMAP = 'heatmap',
  FILL_EXTRUSION = 'fill-extrusion',
  RASTER = 'raster',
  HILLSHADE = 'hillshade',
  BACKGROUND = 'background',
  SKY = 'sky',
}

export enum MaplibreLayerType {
  SYMBOL = 'symbol',
  RASTER = 'raster',
  FILL = 'fill',
  LINE = 'line',
  CIRCLE = 'circle',
  HEATMAP = 'heatmap',
  FILL_EXTRUSION = 'fill-extrusion',
  HILLSHADE = 'hillshade',
  BACKGROUND = 'background',
}

export type MapboxLayerConfiguration = {
  id: string
  type: MapboxLayerType
  source: string | TileSource
  slot?: string
  // Allow any additional properties for layer-specific configuration
  [key: string]: any
}

export type MaplibreLayerConfiguration = {
  id: string
  type: MaplibreLayerType
  source: string | TileSource
  // Allow any additional properties for layer-specific configuration
  [key: string]: any
}

export enum LayerType {
  CUSTOM = 'custom',
  STREET_VIEW = 'street-view',
  TRANSIT = 'transit',
  FRIENDS = 'friends',
  TRACKERS = 'trackers',
  NOTES = 'notes',
  /** A raster source the satellite basemap can draw; never an overlay. */
  IMAGERY = 'imagery',
}

/**
 * Layer types never added to the map as overlays. Friends, trackers and notes
 * are Vue markers drawn by their own services; imagery is drawn inside the
 * satellite basemap. Handing one to `addLayer` would just warn about a missing
 * source.
 */
export const NON_OVERLAY_LAYER_TYPES: ReadonlySet<LayerType> = new Set([
  LayerType.FRIENDS,
  LayerType.TRACKERS,
  LayerType.NOTES,
  LayerType.IMAGERY,
])

/**
 * Origin describes where a layer/group's canonical definition lives.
 * - 'default': projected from a server-side template (no DB row per user)
 * - 'custom':  user-created or cloned-from-default DB row, fully user-owned
 * - 'core':    hardcoded client-side layer (search results, place polygons, etc.)
 */
/**
 * Where a layer came from.
 *
 * `virtual` layers have no `layers` row and never will: they are projected
 * client-side from other state (today, the user's collections). Their names
 * are E2EE, so persisting them would hand the server plaintext it is not
 * supposed to have. Every mutation path must skip them.
 */
export type LayerOrigin = 'default' | 'custom' | 'core' | 'virtual'

export interface Layer {
  id: string
  name: string
  type: LayerType
  engine: MapEngine[]
  showInLayerSelector: boolean
  visible: boolean
  fadeBasemap?: boolean
  icon?: string | null
  order: number
  groupId: string | null
  configuration: {
    id: string
    type: MapboxLayerType
    source:
      | string
      | {
          id: string
          type: SourceType
          [key: string]: any
        }
    slot?: string
    [key: string]: any
  }
  isSubLayer?: boolean
  enabled?: boolean
  integrationId?: string | null
  // Synthesized on the client when composing default templates + user state.
  // Never set for core layers or fresh custom layers.
  origin?: LayerOrigin
  userId?: string
  /** Archived items stay in the library but leave the map and the selector. */
  archivedAt?: string | null
  createdAt?: string
  updatedAt?: string
}

export interface LayerGroup {
  id: string
  name: string
  showInLayerSelector: boolean
  visible: boolean
  fadeBasemap?: boolean
  /** Basemap layers this group draws with; see `DefaultLayerGroupTemplate`. */
  basemapGroup?: string
  icon?: string
  order: number
  parentGroupId?: string | null
  integrationId?: string | null
  origin?: LayerOrigin
  userId: string
  archivedAt?: string | null
  createdAt: string
  updatedAt: string
}

// Simplified type for groups with their layers
export interface LayerGroupWithLayers extends LayerGroup {
  layers: Layer[]
}

export enum StreetViewType {
  MAPILLARY = 'mapillary',
  STREET_VIEW = 'street-view',
}

export type StreetViewImage = {
  type: StreetViewType
  id: string
}

export type PegmanLayerType = {
  POSITION: 'pegman-position'
  FOV: 'pegman-fov'
}

export const PEGMAN_LAYERS: PegmanLayerType = {
  POSITION: 'pegman-position',
  FOV: 'pegman-fov',
} as const

export type Pegman = {
  pov: {
    bearing: number
  }
  position: LngLat
  fov: number
  visible?: boolean
}

export const MarkerIds = {
  SELECTED_POI: 'selected-poi',
} as const

export type MarkerId = (typeof MarkerIds)[keyof typeof MarkerIds]

// Map control visibility settings
export enum ControlVisibility {
  ALWAYS = 'always',
  NEVER = 'never',
  WHILE_ROTATING = 'while-rotating', // for compass
  WHILE_ZOOMING = 'while-zooming', // for scale
  WHILE_ACTIVE = 'while-active', // for street view (when toggled on)
}

export interface MapControlSettings {
  zoom: ControlVisibility.ALWAYS | ControlVisibility.NEVER
  compass:
    | ControlVisibility.ALWAYS
    | ControlVisibility.WHILE_ROTATING
    | ControlVisibility.NEVER
  scale:
    | ControlVisibility.ALWAYS
    | ControlVisibility.WHILE_ZOOMING
    | ControlVisibility.NEVER
  streetView:
    | ControlVisibility.ALWAYS
    | ControlVisibility.WHILE_ACTIVE
    | ControlVisibility.NEVER
  locate: ControlVisibility.ALWAYS | ControlVisibility.NEVER
  weather: ControlVisibility.ALWAYS | ControlVisibility.NEVER
  camera: ControlVisibility.ALWAYS | ControlVisibility.NEVER
}

export enum UnitSystem {
  METRIC = 'metric',
  IMPERIAL = 'imperial',
}

/**
 * `mapService.fitBounds` — the obstruction-aware wrapper, not the raw
 * strategy call. Services that frame content take it as a parameter so the
 * fit lands inside the visible map area (not under the sheets) and re-fires
 * once a drawer animation settles.
 */
export type FitBoundsFn = (
  bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number },
  options?: any,
) => void

export type DefaultStateType = 'layer' | 'group'

export interface DefaultUserStateRow {
  userId: string
  templateId: string
  type: DefaultStateType
  /**
   * Whether the user removed this template from their library. `null` means
   * they never said either way, so the template's `installedByDefault` decides.
   */
  hidden: boolean | null
  visible: boolean | null
  order: number | null
  enabled: boolean | null
  showInLayerSelector: boolean | null
  groupId: string | null
  parentGroupId: string | null
  archivedAt?: string | null
  createdAt: string
  updatedAt: string
}
