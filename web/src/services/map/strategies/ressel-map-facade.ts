import type { FitBoundsOptions, LngLat } from '@/types/map.types'
import type {
  Insets,
  ResselCameraState,
  ResselEvents,
  ResselMap,
  ResselMarker,
  ResselModule,
  ResselOptions,
  ScreenPoint,
} from '@/types/ressel.types'
import { boundsObject, lngLatObject, toLngLat, toPoint, type PointLike } from '@/lib/map/camera/point-like'

const MOVE_END_MS = 150
const EASE_SECONDS = 0.3

type Listener = (event?: any) => void

interface CameraRequest {
  center?: unknown
  zoom?: number
  bearing?: number
  pitch?: number
  duration?: number
  animate?: boolean
  padding?: Partial<Insets>
}

/**
 * Ressel behind the slice of MapLibre's `Map` API the app calls on
 * `mapInstance`: camera, projection, events and DOM markers. It has no style,
 * so lookups of one find nothing and features drawn with style layers stay off.
 */
export class ResselMapFacade {
  readonly canvas = document.createElement('canvas')
  engine: ResselMap | null = null

  /** The camera before the engine is up, and after it is gone. */
  private camera: ResselCameraState
  private movedEarly = false
  private listeners = new Map<string, Set<Listener>>()
  private markers = new Set<ResselMarkerFacade>()
  private moveEndTimer: ReturnType<typeof setTimeout> | null = null
  /** Bearing before the person's present gesture, or null without one. */
  private turnedFrom: number | null = null
  private bearing: number
  private destroyed = false

  constructor(readonly container: HTMLElement, module: ResselModule, options: ResselOptions) {
    this.camera = options.camera
    this.bearing = options.camera.bearing
    this.canvas.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;touch-action:none'
    container.appendChild(this.canvas)

    void module.open(this.canvas, options).then(engine => {
      if (this.destroyed) {
        engine.destroy()
        return
      }
      if (this.movedEarly) engine.camera.jump(this.camera)
      this.engine = engine
      engine.on('camera', event => this.cameraMoved(event))
      engine.on('tap', ({ hits, at, screen }) => this.emit('tap', { hits, lngLat: at, point: screen }))
      engine.on('press', ({ at, screen, pointer }) => this.emit('contextmenu', { lngLat: at, point: screen, pointer }))
      for (const marker of this.markers) marker.attach(engine)
      this.emit('load')
    }).catch(error => {
      if (this.destroyed) return
      console.error('[ressel] could not start', error)
      this.emit('error', { error })
    })
  }

  private cameraMoved({ camera, cause }: ResselEvents['camera']) {
    if (cause === 'person') this.turnedFrom ??= this.bearing
    this.bearing = camera.bearing
    this.emit('move')
    if (this.moveEndTimer) clearTimeout(this.moveEndTimer)
    this.moveEndTimer = setTimeout(() => {
      this.moveEndTimer = null
      const turned = this.turnedFrom !== null && this.turnedFrom !== this.bearing
      this.turnedFrom = null
      this.emit('moveend')
      if (turned) this.emit('rotateend')
    }, MOVE_END_MS)
  }

  on(type: string, listener: Listener) {
    if (!this.listeners.has(type)) this.listeners.set(type, new Set())
    this.listeners.get(type)!.add(listener)
    return this
  }

  off(type: string, listener: Listener) {
    this.listeners.get(type)?.delete(listener)
    return this
  }

  once(type: string, listener: Listener) {
    const wrapped: Listener = event => {
      this.off(type, wrapped)
      listener(event)
    }
    return this.on(type, wrapped)
  }

  private emit(type: string, event?: unknown) {
    for (const listener of [...(this.listeners.get(type) ?? [])]) listener(event)
  }

  private get state(): ResselCameraState {
    return this.engine?.camera.state ?? this.camera
  }

  getCenter() {
    return lngLatObject(this.state.center)
  }

  getZoom() {
    return this.state.zoom
  }

  getBearing() {
    return this.state.bearing
  }

  getPitch() {
    return this.state.pitch
  }

  getCanvas() {
    return this.canvas
  }

  getCanvasContainer() {
    return this.container
  }

  getContainer() {
    return this.container
  }

  project(lngLat: unknown): ScreenPoint {
    return this.engine?.toScreen(toLngLat(lngLat)) ?? { x: NaN, y: NaN }
  }

  unproject(point: PointLike) {
    const lngLat = this.engine?.toPlace(toPoint(point))
    return lngLat ? lngLatObject(lngLat) : null
  }

  getBounds() {
    return this.engine ? boundsObject(this.engine.visibleArea()) : null
  }

  private target({ center, zoom, bearing, pitch }: CameraRequest): Partial<ResselCameraState> {
    return {
      ...(center !== undefined && { center: toLngLat(center) }),
      ...(zoom !== undefined && { zoom }),
      ...(bearing !== undefined && { bearing }),
      ...(pitch !== undefined && { pitch }),
    }
  }

  jumpTo(request: CameraRequest) {
    const camera = this.engine?.camera
    if (!camera) {
      this.camera = { ...this.camera, ...this.target(request) }
      this.movedEarly = true
      return
    }
    const target = this.target(request)
    if (request.padding) camera.setCovered(request.padding)
    camera.jump({ center: camera.state.center, ...target })
  }

  flyTo(request: CameraRequest) {
    const camera = this.engine?.camera
    if (!camera || request.animate === false || request.duration === 0) {
      this.jumpTo(request)
      return
    }
    if (request.padding) camera.setCovered(request.padding)
    camera.ease(
      this.target(request),
      request.duration === undefined ? {} : { seconds: request.duration / 1000 },
    )
  }

  easeTo(request: CameraRequest) {
    this.flyTo({ duration: EASE_SECONDS * 1000, ...request })
  }

  /** Seen from straight above unless a bearing or pitch is given. */
  fitBounds(bounds: [[number, number], [number, number]], options: FitBoundsOptions = {}) {
    const [[west, south], [east, north]] = bounds
    const margin = typeof options.padding === 'number'
      ? { top: options.padding, right: options.padding, bottom: options.padding, left: options.padding }
      : options.padding
    this.engine?.camera.show({ west, south, east, north }, {
      margin,
      maxZoom: options.maxZoom,
      bearing: options.bearing ?? 0,
      pitch: options.pitch ?? 0,
      seconds: options.animate === false ? 0 : (options.duration ?? 1000) / 1000,
    })
  }

  zoomIn() {
    this.easeTo({ zoom: this.getZoom() + 1 })
  }

  zoomOut() {
    this.easeTo({ zoom: this.getZoom() - 1 })
  }

  resize() {
    this.engine?.resize()
  }

  getPadding(): Insets {
    return this.engine ? { ...this.engine.camera.covered } : { top: 0, right: 0, bottom: 0, left: 0 }
  }

  setPadding(padding: Partial<Insets>) {
    this.engine?.camera.setCovered(padding)
  }

  isMoving() {
    return this.moveEndTimer !== null
  }

  isStyleLoaded() {
    return !!this.engine
  }

  loaded() {
    return !!this.engine
  }

  getStyle() {
    return undefined
  }

  getSource() {
    return undefined
  }

  getLayer() {
    return undefined
  }

  addMarker(marker: ResselMarkerFacade) {
    this.markers.add(marker)
    if (this.engine) marker.attach(this.engine)
  }

  removeMarker(marker: ResselMarkerFacade) {
    this.markers.delete(marker)
  }

  remove() {
    this.destroyed = true
    if (this.moveEndTimer) clearTimeout(this.moveEndTimer)
    this.moveEndTimer = null
    this.listeners.clear()
    this.camera = this.state
    for (const marker of [...this.markers]) marker.remove()
    this.engine?.destroy()
    this.engine = null
    this.canvas.remove()
  }
}

type MarkerChange = Partial<{ at: LngLat; heading: number; turnsWith: 'map' | 'screen'; offset: ScreenPoint }>

/** A DOM element the engine holds at a place, with the slice of MapLibre's `Marker` the app uses. */
export class ResselMarkerFacade {
  private map: ResselMapFacade | null = null
  private marker: ResselMarker | null = null
  private state: MarkerChange & { at: LngLat } = { at: { lng: 0, lat: 0 } }
  private dragListeners: ['drag' | 'dragend', () => void][] = []

  constructor(readonly element: HTMLElement, private readonly draggable = false) {}

  attach(engine: ResselMap) {
    this.marker = engine.attach(this.element, {
      stand: 'surface',
      anchor: 'center',
      draggable: this.draggable,
      ...this.state,
    })
    for (const [event, listener] of this.dragListeners) this.listen(event, listener)
  }

  private listen(event: 'drag' | 'dragend', listener: () => void) {
    this.marker!.on(event, ({ at }) => {
      this.state.at = at
      listener()
    })
  }

  private set(change: MarkerChange) {
    Object.assign(this.state, change)
    this.marker?.set(change)
    return this
  }

  setLngLat(lngLat: unknown) {
    return this.set({ at: toLngLat(lngLat) })
  }

  getLngLat() {
    return lngLatObject(this.state.at)
  }

  getElement() {
    return this.element
  }

  addTo(map: ResselMapFacade) {
    this.map = map
    map.addMarker(this)
    return this
  }

  remove() {
    this.marker?.remove()
    this.marker = null
    this.map?.removeMarker(this)
    this.map = null
    return this
  }

  on(event: 'drag' | 'dragend', listener: () => void) {
    this.dragListeners.push([event, listener])
    if (this.marker) this.listen(event, listener)
    return this
  }

  setOffset([x, y]: [number, number]) {
    return this.set({ offset: { x, y } })
  }

  setRotation(heading: number) {
    return this.set({ heading })
  }

  setRotationAlignment(alignment: 'map' | 'viewport' | 'auto') {
    return this.set({ turnsWith: alignment === 'map' ? 'map' : 'screen' })
  }

  setPitchAlignment() {
    return this
  }
}
