/** The part of the Ressel engine's module the app uses. The engine is not a dependency: see `lib/map/ressel/load-ressel.ts`. */
import type { LngLat } from '@/types/map.types'

export interface ScreenPoint {
  x: number
  y: number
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
  center: LngLat
  zoom: number
  bearing: number
  pitch: number
}

export interface ResselMove {
  seconds?: number
  maxZoom?: number
  margin?: Partial<Insets>
  bearing?: number
  pitch?: number
}

export interface ResselCamera {
  readonly state: ResselCameraState
  readonly covered: Insets
  /** Immediate: `state` is the new camera when it returns. */
  jump(to: Partial<ResselCameraState>): void
  ease(to: Partial<ResselCameraState>, move?: ResselMove): void
  show(what: ResselBounds | LngLat, move?: ResselMove): void
  /** Screen edges hidden under the app's own panels. */
  setCovered(covered: Partial<Insets>): void
}

export interface ResselLook {
  theme: string
  dark: boolean
  globe: boolean
  buildings: boolean
  objects: boolean
  terrain: boolean
  shadows: boolean
  labels: { places: boolean; roads: boolean; settlements: boolean; transit: boolean }
}

export type ResselHit = {
  kind: string
  key: string
  name?: string
  at: LngLat
  osm?: { type: 'node' | 'way' | 'relation'; id: string }
}

export interface ResselEvents {
  camera: { camera: ResselCameraState; cause: 'person' | 'animation' | 'follow' | 'app' }
  tap: { hits: ResselHit[]; at: LngLat; screen: ScreenPoint }
  /** A long press or a right click. */
  press: { at: LngLat; screen: ScreenPoint; pointer: 'touch' | 'pen' | 'mouse' }
}

export interface ResselMarkerState {
  at: LngLat
  stand: 'ground' | 'surface'
  anchor: 'center' | 'bottom'
  draggable: boolean
  heading: number
  turnsWith: 'map' | 'screen'
  offset: ScreenPoint
}

export interface ResselMarker {
  readonly at: LngLat
  set(change: Partial<ResselMarkerState>): void
  on(event: 'drag' | 'dragend', listener: (event: { at: LngLat }) => void): () => void
  remove(): void
}

export interface ResselMap {
  readonly camera: ResselCamera
  on<K extends keyof ResselEvents>(event: K, listener: (event: ResselEvents[K]) => void): () => void
  setLook(look: Partial<ResselLook>): void
  setLanguage(languages: string[]): void
  attach(element: HTMLElement, state: Partial<ResselMarkerState> & { at: LngLat }): ResselMarker
  /** Null where the place is not on screen, such as behind the globe. */
  toScreen(at: LngLat): ScreenPoint | null
  /** Null above the horizon. */
  toPlace(point: ScreenPoint): LngLat | null
  visibleArea(): ResselBounds
  resize(): void
  destroy(): void
}

export interface ResselOptions {
  /** Answers every request for map data; addresses are relative to the tile server's root. */
  fetch(address: string, init?: RequestInit): Promise<Response>
  camera: ResselCameraState
  look: ResselLook
  language: string[]
}

export interface ResselModule {
  open(canvas: HTMLCanvasElement, options: ResselOptions): Promise<ResselMap>
}
