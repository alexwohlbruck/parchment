import type { LngLatLike, Map as MapboxMap } from 'mapbox-gl'
import type {
  DefaultLayerUserState,
  Layer as LayerRow,
  LayerGroup as LayerGroupRow,
} from '@server/schema/layers.schema'
import { LayerType, MapEngine } from '@server/types/layers.types'
import type { ClientRow } from '@/types/row.types'
import type { Serialized } from '@server/types/wire.types'
import type { Map as MaplibreMap } from 'maplibre-gl'
import type { Image } from 'mapillary-js'
import { Place } from '@/types/place.types'
import type { IndoorFocus } from '@/lib/indoor/indoor-venue'

// TODO: Use types from official libs
// import { LayerSpecification, VectorSourceSpecification } from 'mapbox-gl'

export const BASEMAPS = ['standard', 'satellite', 'hybrid'] as const
export type Basemap = (typeof BASEMAPS)[number]
/** Basemap style. Light/dark is driven by the app theme, not by this. */
export const MAP_STYLE_IDS = ['charlotte', 'chart', 'cupertino', 'mountain-view'] as const
export type MapStyleId = (typeof MAP_STYLE_IDS)[number]
export const MAP_STYLE_NAMES: Record<MapStyleId, string> = {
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

export { MapEngine, LayerType }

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
  [MapEngine.IMMERSIVE]: [MapProjection.MERCATOR, MapProjection.GLOBE],
  [MapEngine.RESSEL]: [MapProjection.MERCATOR, MapProjection.GLOBE],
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

/** The native apps' mouse and trackpad scheme: Natural is Apple and Google Maps', Classic is MapLibre GL JS's. */
export enum PointerGestures {
  NATURAL = 'natural',
  CLASSIC = 'classic',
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
   * Draw the scene's repeated objects (trees today, street furniture later) as
   * models rather than as the flat marks that stand in for them.
   */
  objects3d: boolean
  /** Cast shadows and ground occlusion under 3D buildings and objects. MapLibre only. */
  shadows: ShadowMode
  /** A day of the year, 0-364, the seasons are pinned to instead of today; set only from the developer page. */
  plantDay: number | null
  /** Plants, grass and woods change through the year; off, they stay in high summer. MapLibre only. */
  seasons: boolean
  /** Shade the slopes of hills. Ressel only. */
  hillshade: boolean
  /** Light the map by the sun of the map's time; off, by one fixed light. Ressel only. */
  sunByTime: boolean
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
  /** Read by the native apps; the web always zooms on scroll. */
  pointerGestures: PointerGestures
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
  /** An engine without a style is up and can draw overlays; there is no `style.load` then. */
  'overlays.ready': MapInstance
  /** The live style repainted in place, for a theme switch, without a `style.load`. */
  restyle: MapInstance
  contextmenu: {
    lngLat: LngLat
    point: { x: number; y: number }
    /** `touch`, `pen` or `mouse` when the browser says which input opened it. */
    pointerType: string | null
  }
  // TODO: Fold this into 'click' event
  'click:friend-marker': {
    friendHandle: string
  }
  'click:tracker-marker': {
    trackerId: string
  }
  'click:device-marker': {
    deviceId: string
  }
  indoor: IndoorFocus
  /** Credits the 3D imagery on screen requires, or null while none is drawn. */
  'imagery:credits': string | null
  /** Google refused the 3D imagery, so it is left out for the rest of the session. */
  'imagery:refused': void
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

/** The style-spec layer a custom layer draws, with its source inlined or named. */
export interface LayerConfiguration {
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

type LocalLayerColumns = 'fadeBasemap' | 'isSubLayer' | 'enabled' | 'userId' | 'createdAt' | 'updatedAt'

/**
 * A `layers` row, a default template projected onto the same shape, or a
 * layer the client makes up (`origin`). Only rows carry the owner and dates.
 */
export type Layer = Omit<ClientRow<LayerRow, LocalLayerColumns>, 'configuration' | 'groupId'> & {
  groupId: string | null
  configuration: LayerConfiguration
  origin?: LayerOrigin
}

export type LayerGroup = Omit<ClientRow<LayerGroupRow, 'fadeBasemap'>, 'icon'> & {
  icon?: string
  /** Basemap layers this group draws with; see `DefaultLayerGroupTemplate`. */
  basemapGroup?: string
  origin?: LayerOrigin
}

// Simplified type for groups with their layers
export interface LayerGroupWithLayers extends LayerGroup {
  layers: Layer[]
}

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
export interface FitBoundsOptions {
  padding?: number | { top?: number; right?: number; bottom?: number; left?: number }
  duration?: number
  maxZoom?: number
  bearing?: number
  pitch?: number
  easing?: (t: number) => number
  animate?: boolean
  linear?: boolean
  essential?: boolean
}

export type FitBoundsFn = (
  bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number },
  options?: FitBoundsOptions,
) => void

export type DefaultStateType = 'layer' | 'group'

export type DefaultUserStateRow = Serialized<DefaultLayerUserState>

export interface DefaultStatePatch {
  hidden?: boolean | null
  visible?: boolean | null
  order?: number | null
  enabled?: boolean | null
  showInLayerSelector?: boolean | null
  groupId?: string | null
  parentGroupId?: string | null
  /** Sent as a flag; the server stamps `archivedAt`. */
  archived?: boolean
}
