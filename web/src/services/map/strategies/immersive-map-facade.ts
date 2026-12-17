import {
  CameraFlightOptions,
  ImmersiveMap,
  ImmersiveMapCameraController,
  ImmersiveMapCameraPosition,
  ImmersiveMapLayersController,
  type ImmersiveMapSettings,
} from '@artembobkin/immersive-map'
import type { FitBoundsOptions, LngLat } from '@/types/map.types'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import {
  immersiveZoomFromMaplibre,
  maplibreZoomFromImmersive,
  projectLngLat,
  unprojectPoint,
  zoomToFit,
  type ViewCamera,
} from '@/lib/map/immersive/immersive-camera'

const DEG = Math.PI / 180
const MOVE_END_MS = 150
const TAP_TOLERANCE_PX = 6
const TAP_MAX_MS = 400

type Listener = (event?: any) => void
type PointLike = [number, number] | { x: number; y: number }

interface Padding {
  top: number
  bottom: number
  left: number
  right: number
}

interface CameraRequest {
  center?: unknown
  zoom?: number
  bearing?: number
  pitch?: number
  duration?: number
  animate?: boolean
  padding?: Partial<Padding>
}

const NO_PADDING: Padding = { top: 0, bottom: 0, left: 0, right: 0 }

function toPoint(point: PointLike) {
  return Array.isArray(point) ? { x: point[0], y: point[1] } : point
}

function toLngLat(value: unknown): LngLat {
  const [lng, lat] = resolveMapCenter(value)
  return { lng, lat }
}

function lngLatObject({ lng, lat }: LngLat) {
  return { lng, lat, toArray: () => [lng, lat] as [number, number] }
}

/**
 * ImmersiveMap behind the slice of MapLibre's `Map` API the app calls on
 * `mapInstance`: the camera in MapLibre's units (degrees, MapLibre zoom, its
 * bearing sign), projection, events and DOM markers. Everything else the app
 * reaches for on a MapLibre map is absent, so those features stay off here.
 */
export class ImmersiveMapFacade {
  readonly cameraController = new ImmersiveMapCameraController()
  readonly layers = new ImmersiveMapLayersController()
  engine: ImmersiveMap | null = null
  /** The flat-map share of the last frame: 0 a globe, 1 a plane. */
  transition = 1

  /** The engine's camera, centred on the canvas. The app's centre is the middle of the padded area instead, as on MapLibre. */
  private camera: ViewCamera
  private padding: Padding = NO_PADDING
  private listeners = new Map<string, Set<Listener>>()
  private markers = new Set<ImmersiveMarker>()
  private moveEndTimer: ReturnType<typeof setTimeout> | null = null
  private teardown: (() => void)[] = []
  private destroyed = false

  constructor(
    readonly container: HTMLElement,
    camera: ViewCamera,
    settings: ImmersiveMapSettings,
  ) {
    this.camera = camera
    this.cameraController.onCameraPositionChanged = position => this.cameraMoved(position)

    void ImmersiveMap.create({
      container,
      settings,
      camera: this.enginePosition(camera),
      cameraController: this.cameraController,
      layers: this.layers,
      loadingIndicator: false,
    }).then(engine => {
      if (this.destroyed) {
        engine.destroy()
        return
      }
      this.engine = engine
      this.teardown.push(engine.onFrame(frame => { this.transition = frame.transition }))
      this.listenForTaps(engine.canvas)
      this.syncMarkers()
      this.emit('load')
    }).catch(error => {
      console.error('[immersive-map] could not start', error)
      this.emit('error', { error })
    })
  }

  private get viewport() {
    return { width: this.container.clientWidth, height: this.container.clientHeight || 1 }
  }

  private enginePosition(camera: ViewCamera) {
    return ImmersiveMapCameraPosition.make(
      camera.center.lat,
      camera.center.lng,
      immersiveZoomFromMaplibre(camera.zoom, this.viewport.height, this.globeRadiusScale()),
      -camera.bearing * DEG,
      camera.pitch * DEG,
    )
  }

  private globeRadiusScale() {
    return this.engine?.settings.presentation.globeRadiusScale
  }

  private cameraMoved(position: ImmersiveMapCameraPosition) {
    this.camera = {
      center: { lng: position.longitudeDegrees, lat: position.latitudeDegrees },
      zoom: maplibreZoomFromImmersive(position.zoom, this.viewport.height, this.globeRadiusScale()),
      bearing: -position.bearing / DEG,
      pitch: position.pitch / DEG,
    }
    this.emit('move')
    if (this.moveEndTimer) clearTimeout(this.moveEndTimer)
    this.moveEndTimer = setTimeout(() => {
      this.moveEndTimer = null
      this.emit('moveend')
    }, MOVE_END_MS)
    for (const marker of this.markers) marker.cameraMoved(this.camera.bearing)
  }

  /** The engine reports taps on its own pins and layers only; a tap on the bare map is read off the canvas. */
  private listenForTaps(canvas: HTMLCanvasElement) {
    let down: { x: number; y: number; at: number } | null = null
    const onDown = (event: PointerEvent) => {
      down = event.isPrimary && event.button === 0 ? { x: event.clientX, y: event.clientY, at: performance.now() } : null
    }
    const onUp = (event: PointerEvent) => {
      if (!down) return
      const still = Math.hypot(event.clientX - down.x, event.clientY - down.y) <= TAP_TOLERANCE_PX
      const quick = performance.now() - down.at <= TAP_MAX_MS
      down = null
      if (still && quick) this.emitAt('click', event)
    }
    const onContextMenu = (event: MouseEvent) => {
      event.preventDefault()
      this.emitAt('contextmenu', event)
    }
    canvas.addEventListener('pointerdown', onDown)
    canvas.addEventListener('pointerup', onUp)
    canvas.addEventListener('contextmenu', onContextMenu)
    this.teardown.push(() => {
      canvas.removeEventListener('pointerdown', onDown)
      canvas.removeEventListener('pointerup', onUp)
      canvas.removeEventListener('contextmenu', onContextMenu)
    })
  }

  private emitAt(type: string, event: MouseEvent) {
    const rect = this.container.getBoundingClientRect()
    const point = { x: event.clientX - rect.left, y: event.clientY - rect.top }
    const lngLat = this.unproject(point)
    if (lngLat) this.emit(type, { point, lngLat, originalEvent: event })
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

  /** The screen point the app's centre sits on: the middle of the padded area. */
  private focus() {
    const { width, height } = this.viewport
    return {
      x: (width + this.padding.left - this.padding.right) / 2,
      y: (height + this.padding.top - this.padding.bottom) / 2,
    }
  }

  /** The canvas-centred camera that puts `camera.center` on the padded focus. */
  private engineCamera(camera: ViewCamera): ViewCamera {
    const { width, height } = this.viewport
    const focus = this.focus()
    const canvasCenter = unprojectPoint({ x: width - focus.x, y: height - focus.y }, camera, this.viewport)
    return { ...camera, center: canvasCenter ?? camera.center }
  }

  getCenter() {
    return lngLatObject(unprojectPoint(this.focus(), this.camera, this.viewport) ?? this.camera.center)
  }

  getZoom() {
    return this.camera.zoom
  }

  getBearing() {
    return this.camera.bearing
  }

  getPitch() {
    return this.camera.pitch
  }

  getCanvas(): HTMLCanvasElement | HTMLElement {
    return this.engine?.canvas ?? this.container
  }

  getCanvasContainer() {
    return this.container
  }

  getContainer() {
    return this.container
  }

  project(lngLat: unknown) {
    return projectLngLat(toLngLat(lngLat), this.camera, this.viewport) ?? { x: NaN, y: NaN }
  }

  unproject(point: PointLike) {
    const lngLat = unprojectPoint(toPoint(point), this.camera, this.viewport)
    return lngLat && lngLatObject(lngLat)
  }

  /** The ground in view; a tilted view's top edge is taken where the ground meets the horizon. */
  getBounds() {
    const { width, height } = this.viewport
    const corners = [[0, 0], [width, 0], [0, height], [width, height]].map(([x, y]) => {
      for (let top = y; top <= height; top += Math.max(height / 20, 1)) {
        const lngLat = unprojectPoint({ x, y: top }, this.camera, this.viewport)
        if (lngLat) return lngLat
      }
      return this.camera.center
    })
    const lngs = corners.map(c => c.lng)
    const lats = corners.map(c => c.lat)
    const [west, east, south, north] = [Math.min(...lngs), Math.max(...lngs), Math.min(...lats), Math.max(...lats)]
    return {
      getNorth: () => north,
      getSouth: () => south,
      getEast: () => east,
      getWest: () => west,
      toArray: () => [[west, south], [east, north]],
    }
  }

  /** The engine camera a request asks for; padding it names applies from here on. */
  private resolve(request: CameraRequest): ViewCamera {
    const center = request.center === undefined ? this.getCenter() : toLngLat(request.center)
    if (request.padding) this.padding = { ...this.padding, ...request.padding }
    return this.engineCamera({
      center,
      zoom: request.zoom ?? this.camera.zoom,
      bearing: request.bearing ?? this.camera.bearing,
      pitch: request.pitch ?? this.camera.pitch,
    })
  }

  /** Synchronous like MapLibre's: the app reads the camera back straight after. */
  jumpTo(request: CameraRequest) {
    this.fly(this.resolve(request), { animate: false })
  }

  flyTo(request: CameraRequest) {
    this.fly(this.resolve(request), request)
  }

  private fly(camera: ViewCamera, { duration, animate }: Pick<CameraRequest, 'duration' | 'animate'>) {
    if (animate === false || duration === 0) {
      this.camera = camera
      this.cameraController.jump(this.enginePosition(camera))
      this.emit('move')
      return
    }
    this.cameraController.fly(
      this.enginePosition(camera),
      duration === undefined ? CameraFlightOptions.default : CameraFlightOptions.make(duration / 1000),
    )
  }

  easeTo(request: CameraRequest) {
    this.flyTo({ duration: 300, ...request })
  }

  /** Fits bounds inside the fit's own padding, seen from straight above unless a bearing or pitch is given. */
  fitBounds(bounds: [[number, number], [number, number]], options: FitBoundsOptions = {}) {
    const [[minLng, minLat], [maxLng, maxLat]] = bounds
    const raw = options.padding ?? 0
    const padding = typeof raw === 'number'
      ? { top: raw, bottom: raw, left: raw, right: raw }
      : { top: raw.top ?? 0, bottom: raw.bottom ?? 0, left: raw.left ?? 0, right: raw.right ?? 0 }
    const zoom = Math.min(zoomToFit({ minLng, minLat, maxLng, maxLat }, this.viewport, padding), options.maxZoom ?? 22)
    const middle = { lng: (minLng + maxLng) / 2, lat: (minLat + maxLat) / 2 }
    const { width, height } = this.viewport
    const canvasCenter = unprojectPoint(
      { x: (width + padding.right - padding.left) / 2, y: (height + padding.bottom - padding.top) / 2 },
      { center: middle, zoom, bearing: 0, pitch: 0 },
      this.viewport,
    ) ?? middle
    this.fly({ center: canvasCenter, zoom, bearing: options.bearing ?? 0, pitch: options.pitch ?? 0 }, options)
  }

  zoomIn() {
    this.easeTo({ zoom: this.camera.zoom + 1 })
  }

  zoomOut() {
    this.easeTo({ zoom: this.camera.zoom - 1 })
  }

  /** The engine sizes its canvas to the container itself. */
  resize() {}

  getPadding(): Padding {
    return { ...this.padding }
  }

  setPadding(padding: Partial<Padding>) {
    this.jumpTo({ padding })
  }

  isMoving() {
    return this.moveEndTimer !== null
  }

  triggerRepaint() {
    this.engine?.requestFrame()
  }

  isStyleLoaded() {
    return !!this.engine
  }

  loaded() {
    return !!this.engine
  }

  async setSettings(change: (settings: ImmersiveMapSettings) => ImmersiveMapSettings) {
    await this.engine?.setSettings(change)
  }

  addMarker(marker: ImmersiveMarker) {
    this.markers.add(marker)
    marker.cameraMoved(this.camera.bearing)
    this.syncMarkers()
  }

  removeMarker(marker: ImmersiveMarker) {
    if (this.markers.delete(marker)) this.syncMarkers()
  }

  syncMarkers() {
    this.engine?.annotations.set([...this.markers], {
      id: marker => marker,
      coordinate: marker => ({ latitude: marker.lngLat.lat, longitude: marker.lngLat.lng }),
      render: marker => marker.element,
      anchor: { x: 0.5, y: 0.5 },
      equals: (previous, next) => previous === next && !next.moved,
    })
    for (const marker of this.markers) marker.moved = false
  }

  remove() {
    this.destroyed = true
    if (this.moveEndTimer) clearTimeout(this.moveEndTimer)
    for (const stop of this.teardown) stop()
    this.teardown = []
    this.listeners.clear()
    this.markers.clear()
    this.engine?.destroy()
    this.engine = null
  }
}

/** A DOM element pinned to a coordinate, with the slice of MapLibre's `Marker` the app uses. */
export class ImmersiveMarker {
  lngLat: LngLat = { lng: 0, lat: 0 }
  moved = false
  private map: ImmersiveMapFacade | null = null
  private rotation = 0
  private alignedToMap = false

  constructor(readonly element: HTMLElement) {}

  setLngLat(lngLat: unknown) {
    this.lngLat = toLngLat(lngLat)
    this.moved = true
    this.map?.syncMarkers()
    return this
  }

  getLngLat() {
    return lngLatObject(this.lngLat)
  }

  getElement() {
    return this.element
  }

  addTo(map: ImmersiveMapFacade) {
    this.map = map
    map.addMarker(this)
    return this
  }

  remove() {
    this.map?.removeMarker(this)
    this.map = null
    return this
  }

  /** Dragging is not supported on this engine. */
  on() {
    return this
  }

  setOffset([x, y]: [number, number]) {
    this.element.style.translate = `${x}px ${y}px`
    return this
  }

  setRotation(degrees: number) {
    this.rotation = degrees
    this.cameraMoved(this.map?.getBearing() ?? 0)
    return this
  }

  setRotationAlignment(alignment: 'map' | 'viewport' | 'auto') {
    this.alignedToMap = alignment === 'map'
    return this
  }

  setPitchAlignment() {
    return this
  }

  cameraMoved(bearing: number) {
    if (!this.rotation && !this.alignedToMap) return
    const degrees = this.alignedToMap ? this.rotation - bearing : this.rotation
    this.element.style.rotate = `${degrees}deg`
  }
}
