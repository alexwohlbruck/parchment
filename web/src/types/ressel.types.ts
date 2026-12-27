/** The part of the Ressel engine's module the app uses. The engine is not a dependency: see `lib/map/ressel/load-ressel.ts`. */

import type { RouteStructure } from '@/types/directions.types'
import type { Basemap } from '@/types/map.types'

export interface ScreenPoint {
  x: number
  y: number
}

/** Degrees. */
export interface ResselPosition {
  lon: number
  lat: number
}

export interface Insets {
  top: number
  right: number
  bottom: number
  left: number
}

export interface ResselBounds {
  west: number
  south: number
  east: number
  north: number
}

/** Zoom counts 512-pixel tiles; bearing is clockwise from north. The centre is the middle of the uncovered part of the screen. */
export interface ResselCameraState {
  center: ResselPosition
  zoom: number
  bearing: number
  pitch: number
}

/** `margin` is kept free on every side. Bearing and pitch stay as they are when left out. */
export interface ResselFrame {
  seconds?: number
  margin?: number
  maxZoom?: number
  bearing?: number
  pitch?: number
}

/** Moves resolve to false when something else took over. */
export interface ResselCamera {
  readonly state: ResselCameraState
  /** Immediate: `state` is the new camera when it returns. */
  jump(to: Partial<ResselCameraState>): void
  ease(to: Partial<ResselCameraState>, move?: { seconds?: number }): Promise<boolean>
  fly(to: Partial<ResselCameraState>, move?: { seconds?: number }): Promise<boolean>
  show(what: ResselBounds, frame?: ResselFrame): Promise<boolean>
  /** The camera `show` would go to. */
  frame(what: ResselBounds, frame?: ResselFrame): ResselCameraState
  /** Screen edges hidden under the app's own panels; with `move: false` the picture stays where it is. */
  setCovered(covered: Partial<Insets>, options?: { move?: boolean }): void
}

export type ResselNameGroup =
  | 'places' | 'nature' | 'roads' | 'routes' | 'airports' | 'food' | 'shops' | 'culture'
  | 'health' | 'transport' | 'outdoors' | 'education' | 'lodging' | 'civic' | 'other'

export interface ResselLook {
  theme: string
  dark: boolean
  show?: Partial<Record<'buildings' | 'facades' | 'landmarks' | 'trees' | 'shading' | 'shadows', boolean>> & {
    names?: Partial<Record<ResselNameGroup, boolean>>
  }
  terrain?: boolean
  /** `time` is the sun of the map's time, null one fixed light. */
  light?: 'time' | null
  /** False is summer all year. */
  seasons?: false
  /** `satellite` is photos alone, `hybrid` photos and names. Both need `imagery`. */
  basemap?: Basemap
  /** The photos, top first: each fills the gaps of those above. */
  imagery?: ResselImagery[]
  /** `auto` is a globe from afar and flat near the streets. */
  shape?: 'flat' | 'auto'
}

export interface ResselImagery {
  tiles: string[]
  tileSize?: number
  minZoom?: number
  maxZoom?: number
  bounds?: { west: number; south: number; east: number; north: number }
  scheme?: 'xyz' | 'tms'
  credit?: string
  /** `hue` in degrees; `saturation` and `contrast` from -1 to 1. */
  tone?: { opacity?: number; hue?: number; saturation?: number; contrast?: number; brightness?: [low: number, high: number] }
}

export interface ResselHit {
  kind: 'place' | 'label' | 'building' | 'overlay' | 'route' | 'vehicle' | 'line' | 'station'
  key: string
  name?: string
  at: ResselPosition
  /** Only on a place or a station. */
  osm?: { type: 'node' | 'way' | 'relation'; id: string }
  /** Metres along a line that was tapped itself, not a bullet on it. */
  along?: number
  /** Only on something the app drew: the name of its overlay. */
  source?: string
  /** Of a style layer, its own id. */
  layer?: string
  properties?: Record<string, unknown>
}

export interface ResselCameraEvent {
  camera: ResselCameraState
  cause: 'person' | 'animation' | 'follow' | 'app'
}

export interface ResselPointerEvent {
  screen: ScreenPoint
  /** Absent in the sky. */
  at?: ResselPosition
  hits: ResselHit[]
  pointer: 'touch' | 'pen' | 'mouse'
}

export interface ResselEvents {
  camerastart: ResselCameraEvent
  camera: ResselCameraEvent
  cameraend: ResselCameraEvent
  /** At rest with everything in view loaded and drawn. */
  settled: { camera: ResselCameraState }
  /** After every frame, with the camera it was drawn with. */
  frame: { camera: ResselCameraState }
  tap: ResselPointerEvent
  /** A long press or a right click. */
  press: ResselPointerEvent
  /** `source` is `graphics` when the engine gave up on the graphics card. */
  error: { error: Error; source?: string }
}

export type ResselAnchor = 'center' | 'bottom' | 'bottom-left' | 'bottom-right'

export interface ResselMarkerState {
  at: ResselPosition
  stand: 'ground' | 'surface'
  anchor: ResselAnchor
  draggable: boolean
  heading: number
  turnsWith: 'map' | 'screen'
  offset: [x: number, y: number]
}

export interface ResselMarker {
  readonly at: ResselPosition
  set(change: Partial<ResselMarkerState>): void
  on(event: 'drag' | 'dragend', listener: (event: { at: ResselPosition }) => void): () => void
  remove(): void
}

/** A value, a property's name or a MapLibre expression. */
export type ResselValue = string | number | unknown[]

export interface ResselOverlayLook {
  /** On the roads and behind buildings, or in front of everything that stands. */
  slot: 'road' | 'label'
  /** Higher is drawn later within a slot. */
  order: number
  lines?: Record<string, ResselValue>
  areas?: Record<string, ResselValue>
  circles?: Record<string, ResselValue>
  /** Icons, by the names of `addIcon`, and names. A plain word is a property; a value of its own needs `['literal', …]`. */
  points?: Record<string, ResselValue>
  text?: Record<string, ResselValue>
  /** Draws only what passes this MapLibre expression. */
  only?: unknown[]
  zooms?: [from: number, until: number]
}

/** `ratio` is how many of its pixels make a CSS pixel; `stretch` the middle that grows round a name, in its pixels. */
export interface ResselIconOptions {
  ratio?: number
  stretch?: [left: number, top: number, right: number, bottom: number]
}

export interface ResselOverlayData {
  type: 'FeatureCollection'
  features: object[]
}

export interface ResselOverlay {
  set(data: ResselOverlayData): void
  setLook(look: ResselOverlayLook): void
  /** One feature as it is now, by the `key` of its hit. */
  get(key: string): { properties: Record<string, unknown> } | undefined
  show(visible: boolean): void
  remove(): void
}

export interface ResselRouteOptions {
  path: [lon: number, lat: number][]
  /** The app's own metres at each point. */
  along: number[]
  /** Colours as `#rrggbb`, each up to so many metres along. */
  legs: { until: number; color: string; casing: string }[]
  /** Metres to the right of the path to draw it. */
  beside: number
  levels: { from: number; until: number; on: 'bridge' | 'ground' }[]
  /** Heights along the path, which win over `levels`. Modules from before them ignore it. */
  structures?: RouteStructure[]
}

export interface ResselRoute {
  /** Metres along it everything before which is behind. */
  progress: number
  set(options: ResselRouteOptions): void
  remove(): void
}

export interface ResselVehicle {
  /** With `route` and `along` it stands where the route runs, on a bridge or under it. */
  pose: { at: ResselPosition; heading: number; route?: ResselRoute; along?: number } | undefined
  set(options: { model: string; color: string }): void
  remove(): void
}

export interface ResselPictureOptions {
  image: string
  /** Its corners, clockwise from the top left. */
  area: ResselPosition[]
  slot: 'ground' | 'road'
  tone: { opacity: number }
}

export interface ResselPicture {
  readonly ready: Promise<void>
  set(change: Partial<ResselPictureOptions>): Promise<void>
  remove(): void
}

/** Made whole or not at all. */
export interface ResselStyleChange {
  /** Null takes a layer away. */
  layers?: Record<string, null>
  /** On top, or under the layer named in `before`. */
  add?: object[]
  sources?: Record<string, object>
}

type Pair = [lng: number, lat: number]

/** An hour of the week in the network's own time; days count from Monday as 0. */
export interface ResselTransitHour { day: number; hour: number }

/** What is left out stays as it is; null clears it. */
export interface ResselTransitView {
  visible?: boolean
  /** The modes that are on. */
  modes?: string[] | null
  /** Shows only what runs then; `time` is the map's own, by the clock where each network runs. */
  at?: ResselTransitHour | 'time' | null
  /** The hour it is: bullets of lines that rest are faint. */
  now?: ResselTransitHour | 'time' | null
  network?: 'full' | 'faint' | 'hidden' | null
  /** Only the stops of these rides, by the tokens of their routes. */
  legs?: { routes: string[]; stops: Pair[] }[] | null
  /** Routes that departure boards say are running, by the feed's stop. */
  boards?: Record<string, string[]> | null
}

/** A transit network from Portolan's tiles. */
export interface ResselTransit {
  show(view: ResselTransitView): void
  /** Brings one route forward, by its token; null none. */
  focus(focus: { route: string; stops?: Pair[]; path?: Pair[]; color?: string } | null): void
  /** What the tiles loaded so far call a route. */
  token(route: string, along?: Pair[]): string | undefined
  /** Routes no tile has. */
  draw(routes: {
    color?: string
    path?: Pair[]
    stops?: { name?: string; at: Pair; lines?: { label: string; color?: string; shape?: string }[] }[]
  }[]): void
  /** Asks again for what was not there. */
  refresh(): void
  remove(): void
}

/** `streets` are the tint and the lanes of streets, `planned` what is proposed or being built. */
export type ResselBicyclePart = 'streets' | 'cycleways' | 'paths' | 'planned' | 'routes'

export interface ResselBicycles {
  /** Called again with other parts, it fetches nothing anew. */
  show(options: { parts: ResselBicyclePart[] }): void
  hide(): void
}

export interface ResselVenue {
  id: number
  name: string
  floors: { floor: number; name: string }[]
  /** Null for its outside. */
  opensOn: number | null
  /** The buildings it stands in, such as `way/12`. */
  buildings: string[]
}

/** The venue in the middle of the map, and the floor of it that shows; null for its outside. */
export interface ResselIndoorState { venue: ResselVenue | null; floor: number | null }

export interface ResselIndoor {
  readonly state: ResselIndoorState
  show(): void
  hide(): void
  setFloor(floor: number | null): void
  /** Shows a guided step's floor until a person picks another; the same `key` again changes nothing. */
  follow(step: { key: string; floor: number } | null): void
  on(event: 'change', listener: (state: ResselIndoorState) => void): () => void
}

/** A set of tiles the engine draws from; `name` is its path on the tile server. */
export interface ResselSource {
  name: string
  part: 'map' | 'buildings' | 'terrain' | 'streets' | 'objects' | 'laid'
  minZoom: number
  maxZoom: number
}

export interface ResselTilesOptions {
  area: { along: ResselPosition[]; metres: number }
  /** Camera zooms. */
  zooms: [least: number, most: number]
  limit?: number
}

export interface ResselMap {
  readonly camera: ResselCamera
  on<K extends keyof ResselEvents>(event: K, listener: (event: ResselEvents[K]) => void): () => void
  setLook(look: ResselLook): Promise<void>
  setLanguage(languages: string[]): void
  attach(element: HTMLElement, state: Partial<ResselMarkerState> & { at: ResselPosition }): ResselMarker
  /** Absent in modules from before overlays. Throws on a look it cannot use. */
  overlay?(name: string, look: ResselOverlayLook): ResselOverlay
  addIcon?(name: string, picture: ImageData, options?: ResselIconOptions): Promise<void>
  /** These three are absent in modules from before navigation. */
  route?(options: ResselRouteOptions): ResselRoute
  addVehicleModel?(name: string, model: { vertices: Float32Array; length: number; width: number; pixels: number }): void
  vehicle?(options: { model: string; color: string }): ResselVehicle
  /** Sources and layers as the MapLibre style specification writes them; resolves to notes on what was not drawn. Absent in older modules. */
  addStyleLayers?(name: string, layers: { sources?: Record<string, object>; layers: object[] }, options?: { slot?: 'ground' | 'road' }): Promise<string[]>
  changeStyleLayers?(name: string, change: ResselStyleChange): Promise<string[]>
  removeStyleLayers?(name: string): void
  setStyleData?(name: string, source: string, data: object | string): Promise<void>
  /** One picture laid on the ground; one of the same name is replaced. Absent in older modules. */
  addImage?(name: string, options: ResselPictureOptions): ResselPicture
  /** `tiles` is the address of Portolan's pyramids. Absent in modules from before transit. */
  transit?(options: { tiles: string } & ResselTransitView): ResselTransit
  /** The one time of the map; null is the present. Absent in modules from before it. */
  readonly time?: { set(to: Date | null, options?: { seconds?: number }): Promise<boolean> }
  /** Floors of terminals, stations and malls. Absent in older modules. */
  readonly indoor?: ResselIndoor
  /** Absent in older modules. */
  sources?(): ResselSource[]
  /** Fetches tiles before the map needs them; rejects when `signal` ends it. Absent in older modules. */
  fetchTiles?(options: ResselTilesOptions, more?: { signal?: AbortSignal }): Promise<unknown>
  /** What `fetchTiles` would fetch; `total` counts past the limit. */
  tilesFor?(options: ResselTilesOptions): { total: number }
  /** The layer for riding, off at first. Absent in older modules. */
  readonly bicycles?: ResselBicycles
  /** What is drawn at a point, topmost first, or anywhere in a box. Absent in older modules. */
  hits?(at: ScreenPoint, options?: { reach?: number }): ResselHit[]
  hits?(within: { from: ScreenPoint; to: ScreenPoint }): ResselHit[]
  /** All of them: what is left out goes back to the engine's default. */
  setGestures?(gestures: ResselGestures): void
  /** Undefined where the place is not on screen, such as behind the globe. */
  project(at: ResselPosition): ScreenPoint | undefined
  /** Undefined above the horizon. */
  unproject(point: ScreenPoint): ResselPosition | undefined
  /** Outline of the ground in the uncovered part of the screen. */
  visibleArea(): ResselPosition[]
  destroy(): void
}

export interface ResselRequest {
  url: string
  signal: AbortSignal
  priority: 'high' | 'low'
}

export interface ResselOptions {
  /** Answers every request of the engine, its own files included. */
  fetch(request: ResselRequest): Promise<Response>
  /** Root of the tile server's addresses. */
  tiles: string
  camera: ResselCameraState
  look: ResselLook
  language: string[]
  gestures?: ResselGestures
  /** Asked once for a picture the map names before `addIcon` gave it. */
  icon?(name: string): void
  /** Whether a tap on a place opens a pin of the engine's own; it does unless told not to. */
  pins?: boolean
}

/** What is left out keeps the engine's default. */
export interface ResselGestures {
  pan?: boolean
  doubleTapZoom?: boolean
  /** A second tap that is held and dragged, to zoom. */
  doubleTapDrag?: boolean
  /** A drag with Shift, to zoom to a box. */
  box?: boolean
  /** Degrees within which a turn goes to north, 0 for never. */
  snapNorth?: number
  /** Further bearings a turn goes to, asked for the map's centre when a hand leaves the map. */
  snapBearings?(center: ResselPosition): number[]
}

export interface ResselModule {
  Ressel: { open(canvas: HTMLCanvasElement, options: ResselOptions): Promise<ResselMap> }
}
