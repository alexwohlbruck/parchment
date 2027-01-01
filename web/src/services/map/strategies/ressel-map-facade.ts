import type { FitBoundsOptions, LngLat } from '@/types/map.types'
import type {
  Insets,
  ResselAnchor,
  ResselCameraState,
  ResselGestures,
  ResselHit,
  ResselIconOptions,
  ResselMap,
  ResselMarker,
  ResselMarkerState,
  ResselModule,
  ResselOptions,
  ResselPosition,
  ScreenPoint,
} from '@/types/ressel.types'
import { drawsStyleLayers, ResselStyleLayers, STYLE_LAYERS } from '@/services/map/strategies/ressel-style-layers'
import { watchPointer } from '@/services/map/strategies/ressel-pointer'
import { ResselLayers } from '@/services/map/strategies/ressel-layers'
import { ResselPictures, type PictureLayer, type PictureSource } from '@/services/map/strategies/ressel-pictures'
import type { StyleLayer } from '@/lib/map/ressel/overlay-look'
import { unprojectPoint } from '@/lib/map/immersive/immersive-camera'
import { boundsObject, lngLatObject, toLngLat, toPoint, type PointLike } from '@/lib/map/camera/point-like'

const EASE_SECONDS = 0.3
const UNCOVERED: Insets = { top: 0, right: 0, bottom: 0, left: 0 }

const position = (value: unknown): ResselPosition => {
  const { lng, lat } = toLngLat(value)
  return { lon: lng, lat }
}
export const lngLat = ({ lon, lat }: ResselPosition): LngLat => ({ lng: lon, lat })

type Listener = (event?: any) => void

type Picture = Pick<ImageData, 'width' | 'height'> & { data: Uint8Array | Uint8ClampedArray }

interface ImageOptions {
  pixelRatio?: number
  /** A distance field, which others are composed from. */
  sdf?: boolean
  stretchX?: [number, number][]
  stretchY?: [number, number][]
}

interface AddedImage {
  picture?: Picture
  pixelRatio: number
  sdf: boolean
}

/** Listeners for this layer hear taps on the engine's transit network, as features like those of Portolan's tiles. */
export const TRANSIT_LAYER = 'transit'

const stationProperties = ({ osm, key }: ResselHit) => (osm ? { osm: `${osm.type}/${osm.id}` } : { gtfs_ids: key })
const routeProperties = ({ properties }: ResselHit) => ({ route: properties?.token, mode: properties?.mode, _feed: properties?.feed })

/** The station or bullet on top, unless a place of the map covers it. A tap on a line itself is not one on a bullet. */
function transitHit(hits: ResselHit[]): ResselHit | undefined {
  const top = hits.find(({ kind, along }) => kind === 'place' || kind === 'station' || (kind === 'line' && along === undefined))
  return top?.kind === 'place' ? undefined : top
}

const isBareStyleHit = ({ kind, layer, source }: ResselHit) => kind === 'overlay' && !layer && !!source?.startsWith(`${STYLE_LAYERS}/`)

/** Beyond this many pixels a box is asked for as one, and not as a point with some reach. */
const REACH_LIMIT = 32
const HOVER = new Set(['mouseenter', 'mousemove', 'mouseleave'])

const seconds = (milliseconds?: number) => (milliseconds === undefined ? undefined : milliseconds / 1000)

interface CameraRequest {
  center?: unknown
  zoom?: number
  bearing?: number
  pitch?: number
  duration?: number
  animate?: boolean
  padding?: Partial<Insets>
}

/** Any gesture stands for a drag, which is what following a traveller breaks off for. */
const PERSON = { originalEvent: true }

/**
 * Ressel behind the slice of MapLibre's `Map` API the app calls on
 * `mapInstance`: camera, projection, events, DOM markers, images and the app's
 * own layers. It has no style, so the basemap's layers and icons are not found.
 */
export class ResselMapFacade {
  readonly canvas = document.createElement('canvas')
  engine: ResselMap | null = null
  /** The app's own layers. */
  overlays: ResselLayers | null = null
  /** People's own layers and canvases; null on an engine that cannot draw them. */
  styled: ResselStyleLayers | null = null
  /** Pictures laid on the ground, such as the night. */
  private pictures: ResselPictures | null = null

  /** The camera before the engine is up, and after it is gone. */
  private camera: ResselCameraState
  private movedEarly = false
  private listeners = new Map<string, Set<Listener>>()
  private layerListeners: { type: string; layer: string; listener: Listener }[] = []
  private markers = new Set<ResselMarkerFacade>()
  private images = new Map<string, AddedImage>()
  private covered = UNCOVERED
  private moving = false
  private bearingAtStart = 0
  private jumpData: unknown
  private destroyed = false
  private stopPointer: () => void
  /** Gestures the app has switched off, over those the map opened with. */
  private gesturesOff: ResselGestures = {}

  constructor(readonly container: HTMLElement, module: ResselModule, private readonly options: ResselOptions) {
    this.camera = options.camera
    this.canvas.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;touch-action:none'
    container.appendChild(this.canvas)
    // A camera that follows jumps every frame, which can end a turn of the wheel before the engine tells of it.
    this.canvas.addEventListener('wheel', ({ deltaY, shiftKey }) => {
      if (!deltaY && !shiftKey) return
      this.emit('dragstart', PERSON)
      this.emit('dragend', PERSON)
    }, { passive: true })

    // Before the engine's own listeners, so that a press can be kept from moving the map.
    this.stopPointer = watchPointer(this.canvas, {
      hears: type => !!this.listeners.get(type)?.size,
      emit: (type, event) => this.emit(type, event),
      unproject: point => this.unproject([point.x, point.y]),
      hoverLayers: () => new Set(this.layerListeners.filter(({ type }) => HOVER.has(type)).map(({ layer }) => layer)),
      layersAt: ({ x, y }) => new Set(this.queryRenderedFeatures([x, y]).map(({ layer }) => layer.id)),
      emitLayer: (type, layer, event) => {
        const features = type === 'mouseleave' ? [] : this.queryRenderedFeatures([event.point.x, event.point.y], { layers: [layer] })
        for (const entry of [...this.layerListeners]) {
          if (entry.type === type && entry.layer === layer) entry.listener({ ...event, features })
        }
      },
      holdStill: still => this.switchGestures(['pan'], !still),
    })

    const icon = (id: string) => this.emit('styleimagemissing', { id })
    void module.Ressel.open(this.canvas, { ...options, icon }).then(engine => {
      if (this.destroyed) {
        engine.destroy()
        return
      }
      if (this.movedEarly) engine.camera.jump(this.camera)
      this.engine = engine
      if (drawsStyleLayers(engine)) this.styled = new ResselStyleLayers(engine)
      if (engine.overlay) this.overlays = new ResselLayers((name, look) => engine.overlay!(name, look))
      if (engine.addImage) this.pictures = new ResselPictures((name, options) => engine.addImage!(name, options), () => this.getZoom())
      if (this.covered !== UNCOVERED) engine.camera.setCovered(this.covered)
      engine.on('camerastart', ({ camera, cause }) => {
        this.moving = true
        this.bearingAtStart = camera.bearing
        if (cause === 'person') this.emit('dragstart', PERSON)
      })
      engine.on('camera', () => {
        this.pictures?.follow()
        this.emit('move')
      })
      engine.on('cameraend', ({ camera, cause }) => {
        this.moving = false
        this.emit('moveend', cause === 'person' ? PERSON : this.jumpData)
        if (cause === 'person') this.emit('dragend', PERSON)
        if (cause === 'person' && camera.bearing !== this.bearingAtStart) this.emit('rotateend')
      })
      engine.on('settled', () => this.emit('idle'))
      engine.on('frame', () => this.emit('render'))
      engine.on('tap', ({ hits: told, at, screen, pointer }) => {
        // A tap names people's own layers without their features, which asking again brings. A finger's
        // tap comes later than the finger, so the map may have moved the place it met.
        const hits = engine.hits && told.some(isBareStyleHit)
          ? engine.hits((at && engine.project(at)) ?? screen, { reach: pointer === 'touch' ? 12 : 4 })
          : told
        if (at && !this.tapLayers({ hits, at, screen })) this.emit('tap', { hits, lngLat: lngLat(at), point: screen })
      })
      engine.on('press', ({ at, screen, pointer }) => {
        if (at) this.emit('contextmenu', { lngLat: lngLat(at), point: screen, pointer })
      })
      engine.on('error', ({ error, source }) => {
        console.error('[ressel]', error)
        if (source === 'graphics') this.emit('error', { error })
      })
      for (const marker of this.markers) marker.attach(engine)
      this.emit('load')
    }, error => {
      if (this.destroyed) return
      console.error('[ressel] could not start', error)
      this.emit('error', { error })
    })
  }

  on(type: string, layerOrListener: string | Listener, layerListener?: Listener) {
    if (typeof layerOrListener === 'string') {
      this.layerListeners.push({ type, layer: layerOrListener, listener: layerListener! })
      return this
    }
    const listener = layerOrListener
    if (!this.listeners.has(type)) this.listeners.set(type, new Set())
    this.listeners.get(type)!.add(listener)
    return this
  }

  off(type: string, layerOrListener: string | Listener, layerListener?: Listener) {
    if (typeof layerOrListener === 'string') {
      this.layerListeners = this.layerListeners.filter(
        entry => entry.type !== type || entry.layer !== layerOrListener || entry.listener !== layerListener,
      )
      return this
    }
    this.listeners.get(type)?.delete(layerOrListener)
    return this
  }

  once(type: string, listener: Listener) {
    const wrapped: Listener = event => {
      this.off(type, wrapped)
      listener(event)
    }
    return this.on(type, wrapped)
  }

  /** Offers a tap to the layers under it, topmost first, as MapLibre's layer `click`. True once one has taken it. */
  private tapLayers({ hits, at, screen }: { hits: ResselHit[]; at: ResselPosition; screen: ScreenPoint }) {
    let taken = false
    const transit = transitHit(hits)
    for (const hit of hits) {
      if (hit.kind !== 'overlay' && hit !== transit) continue
      const source = hit === transit ? TRANSIT_LAYER : hit.layer ?? hit.source
      const event = {
        features: [this.featureOf(hit, source!)],
        lngLat: lngLatObject(lngLat(at)),
        point: screen,
        originalEvent: { stopPropagation: () => { taken = true }, preventDefault() {} },
        preventDefault() {},
      }
      for (const entry of [...this.layerListeners]) {
        if (entry.type === 'click' && entry.layer === source) entry.listener(event)
      }
      if (taken) return true
    }
    return false
  }

  private featureOf(hit: ResselHit, layer: string) {
    const properties = hit.kind === 'station' ? stationProperties(hit) : hit.kind === 'line' ? routeProperties(hit) : hit.properties ?? this.overlays?.properties(layer, hit.key)
    return { layer: { id: layer }, properties, geometry: { type: 'Point' as const, coordinates: [hit.at.lon, hit.at.lat] } }
  }

  /** What the app drew at a point or in a box, topmost first. The basemap has no layers to answer with. */
  queryRenderedFeatures(where: PointLike | [PointLike, PointLike], { layers }: { layers?: string[] } = {}) {
    if (!this.engine?.hits) return []
    const box = Array.isArray(where) && typeof where[0] === 'object' ? (where as [PointLike, PointLike]).map(toPoint) : null
    const [from, to] = box ?? [toPoint(where as PointLike), toPoint(where as PointLike)]
    const reach = Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y)) / 2
    const hits = reach > REACH_LIMIT
      ? this.engine.hits({ from, to })
      : this.engine.hits({ x: (from.x + to.x) / 2, y: (from.y + to.y) / 2 }, { reach })
    const transit = transitHit(hits)
    return hits.flatMap(hit => {
      const layer = hit === transit ? TRANSIT_LAYER : hit.kind === 'overlay' ? hit.layer ?? hit.source : undefined
      return layer && (!layers || layers.includes(layer)) ? [this.featureOf(hit, layer)] : []
    })
  }

  readonly dragPan = this.gesture(['pan'])
  readonly doubleClickZoom = this.gesture(['doubleTapZoom', 'doubleTapDrag'])
  readonly boxZoom = this.gesture(['box'])

  private gesture(names: ('pan' | 'doubleTapZoom' | 'doubleTapDrag' | 'box')[]) {
    return {
      enable: () => this.switchGestures(names, true),
      disable: () => this.switchGestures(names, false),
    }
  }

  private switchGestures(names: ('pan' | 'doubleTapZoom' | 'doubleTapDrag' | 'box')[], on: boolean) {
    this.gesturesOff = { ...this.gesturesOff }
    for (const name of names) {
      if (on) delete this.gesturesOff[name]
      else this.gesturesOff[name] = false
    }
    this.whenUp(engine => engine.setGestures?.({ ...this.options.gestures, ...this.gesturesOff }))
  }

  /** Now, or once the engine is up. */
  whenUp(run: (engine: ResselMap) => void) {
    if (this.engine) run(this.engine)
    else this.once('load', () => this.engine && run(this.engine))
  }

  private emit(type: string, event?: unknown) {
    for (const listener of [...(this.listeners.get(type) ?? [])]) listener(event)
  }

  private get state(): ResselCameraState {
    return this.engine?.camera.state ?? this.camera
  }

  getCenter() {
    return lngLatObject(lngLat(this.state.center))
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

  project(place: unknown): ScreenPoint {
    return this.engine?.project(position(place)) ?? { x: NaN, y: NaN }
  }

  unproject(point: PointLike) {
    const place = this.engine?.unproject(toPoint(point))
    return place ? lngLatObject(lngLat(place)) : null
  }

  getBounds() {
    const area = this.engine?.visibleArea()
    if (!area?.length) return null
    // An outline across the date line goes on past 180 instead of around the world.
    const lons = area.map(({ lon }) => lon + 360 * Math.round((this.state.center.lon - lon) / 360))
    const lats = area.map(({ lat }) => lat)
    return boundsObject({
      west: Math.min(...lons),
      east: Math.max(...lons),
      south: Math.min(...lats),
      north: Math.max(...lats),
    })
  }

  private target({ center, zoom, bearing, pitch }: CameraRequest): Partial<ResselCameraState> {
    return {
      ...(center !== undefined && { center: position(center) }),
      ...(zoom !== undefined && { zoom }),
      ...(bearing !== undefined && { bearing }),
      ...(pitch !== undefined && { pitch }),
    }
  }

  /** `eventData` comes back with the `moveend`, as on MapLibre. */
  jumpTo(request: CameraRequest, eventData?: unknown) {
    this.jumpData = eventData
    const camera = this.engine?.camera
    if (!camera) {
      this.camera = { ...this.camera, ...this.target(request) }
      this.movedEarly = true
      return
    }
    // The centre is held before the covered part changes what the middle is.
    const target = { center: camera.state.center, ...this.target(request) }
    if (request.padding) this.setPadding(request.padding)
    camera.jump(target)
  }

  flyTo(request: CameraRequest) {
    const camera = this.engine?.camera
    if (!camera || request.animate === false || request.duration === 0) {
      this.jumpTo(request)
      return
    }
    if (request.padding) this.setPadding(request.padding)
    this.jumpData = undefined
    void camera.fly(this.target(request), { seconds: seconds(request.duration) })
  }

  easeTo(request: CameraRequest) {
    const camera = this.engine?.camera
    if (!camera || request.animate === false || request.duration === 0) {
      this.jumpTo(request)
      return
    }
    if (request.padding) this.setPadding(request.padding)
    this.jumpData = undefined
    void camera.ease(this.target(request), { seconds: seconds(request.duration) ?? EASE_SECONDS })
  }

  /** Pixels to the right and down that the centre goes. */
  panBy([x, y]: [number, number], options: CameraRequest = {}) {
    const from = this.project(this.getCenter())
    const center = this.unproject([from.x + x, from.y + y])
    if (center) this.easeTo({ ...options, center })
  }

  /** Seen from straight above unless a bearing or pitch is given. */
  fitBounds([[west, south], [east, north]]: [[number, number], [number, number]], options: FitBoundsOptions = {}) {
    const camera = this.engine?.camera
    if (!camera) return
    const bounds = { west, south, east, north }
    const { padding = 0, maxZoom, bearing = 0, pitch = 0, duration = 1000 } = options
    const frame = { maxZoom, bearing, pitch }
    const instant = options.animate === false || duration === 0
    if (typeof padding === 'number' && !instant) {
      void camera.show(bounds, { ...frame, margin: padding, seconds: duration / 1000 })
      return
    }
    const to = typeof padding === 'number'
      ? camera.frame(bounds, { ...frame, margin: padding })
      : this.framedBeside(padding, () => camera.frame(bounds, { ...frame, margin: 0 }))
    if (instant) camera.jump(to)
    else void camera.fly(to, { seconds: duration / 1000 })
  }

  /** Frames with other margins on each side: they count as covered while framing, and the centre is moved back afterwards. */
  private framedBeside(margins: Partial<Insets>, frame: () => ResselCameraState): ResselCameraState {
    const camera = this.engine!.camera
    const { top, right, bottom, left } = { ...UNCOVERED, ...margins }
    const { covered } = this
    camera.setCovered({
      top: covered.top + top,
      right: covered.right + right,
      bottom: covered.bottom + bottom,
      left: covered.left + left,
    }, { move: false })
    const state = frame()
    camera.setCovered(covered, { move: false })
    const viewport = { width: this.container.clientWidth, height: this.container.clientHeight || 1 }
    const center = unprojectPoint(
      { x: (viewport.width + right - left) / 2, y: (viewport.height + bottom - top) / 2 },
      { ...state, center: lngLat(state.center) },
      viewport,
    )
    return center ? { ...state, center: position(center) } : state
  }

  zoomIn() {
    this.easeTo({ zoom: this.getZoom() + 1 })
  }

  zoomOut() {
    this.easeTo({ zoom: this.getZoom() - 1 })
  }

  /** The engine watches its canvas itself. */
  resize() {}

  getPadding(): Insets {
    return { ...this.covered }
  }

  setPadding(padding: Partial<Insets>) {
    this.covered = { ...this.covered, ...padding }
    this.engine?.camera.setCovered(this.covered)
  }

  isMoving() {
    return this.moving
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

  getSource(id: string) {
    return this.styled?.getSource(id) ?? this.overlays?.getSource(id) ?? this.pictures?.getSource(id)
  }

  getLayer(id: string) {
    return this.styled?.getLayer(id) ?? this.overlays?.getLayer(id) ?? this.pictures?.getLayer(id)
  }

  getLayoutProperty(id: string, property: string): unknown {
    return (this.getLayer(id) as { layout?: Record<string, unknown> } | undefined)?.layout?.[property]
  }

  addSource(id: string, source: { type?: string; data?: unknown }) {
    if (source.type === 'geojson') this.overlays?.addSource(id, { data: source.data })
    else if (source.type === 'image') this.pictures?.addSource(id, source as PictureSource)
  }

  removeSource(id: string) {
    this.styled?.removeSource(id)
    this.overlays?.removeSource(id)
    this.pictures?.removeSource(id)
  }

  addLayer(layer: StyleLayer) {
    if (layer.type === 'raster') this.pictures?.addLayer(layer as PictureLayer)
    else this.overlays?.addLayer(layer)
  }

  removeLayer(id: string) {
    this.styled?.removeLayer(id)
    this.overlays?.removeLayer(id)
    this.pictures?.removeLayer(id)
  }

  setLayoutProperty(id: string, property: string, value: unknown) {
    if (property === 'visibility') this.styled?.show(id, value !== 'none')
    this.overlays?.setLayoutProperty(id, property, value)
    if (!this.pictures?.getLayer(id)) return
    this.pictures.setLayoutProperty(id, property, value)
    this.emit('styledata')
  }

  setPaintProperty(id: string, property: string, value: unknown) {
    this.styled?.setPaint(id, property, value)
    this.overlays?.setPaintProperty(id, property, value)
    this.pictures?.setPaintProperty(id, property, value)
  }

  hasImage(id: string) {
    return this.images.has(id)
  }

  /** The art of a badge is all the app reads back. */
  getImage(id: string) {
    const image = this.images.get(id)
    return image?.sdf ? { data: image.picture, pixelRatio: image.pixelRatio, sdf: true } : undefined
  }

  addImage(id: string, picture: Picture, { pixelRatio = 1, sdf = false, stretchX, stretchY }: ImageOptions = {}) {
    this.images.set(id, { picture: sdf ? picture : undefined, pixelRatio, sdf })
    if (sdf) return
    const options: ResselIconOptions = { ratio: pixelRatio }
    if (stretchX && stretchY) options.stretch = [stretchX[0][0], stretchY[0][0], stretchX[0][1], stretchY[0][1]]
    const pixels = new ImageData(new Uint8ClampedArray(picture.data), picture.width, picture.height)
    this.whenUp(engine => {
      engine.addIcon?.(id, pixels, options).catch(error => console.warn(`[ressel] image ${id} not added`, error))
    })
  }

  addMarker(marker: ResselMarkerFacade) {
    this.markers.add(marker)
    if (this.engine) marker.attach(this.engine)
  }

  removeMarker(marker: ResselMarkerFacade) {
    this.markers.delete(marker)
  }

  remove() {
    this.emit('remove')
    this.stopPointer()
    this.destroyed = true
    this.listeners.clear()
    this.layerListeners = []
    this.images.clear()
    this.camera = this.state
    for (const marker of [...this.markers]) marker.remove()
    this.engine?.destroy()
    this.engine = null
    this.overlays = null
    this.styled?.remove()
    this.styled = null
    this.pictures = null
    this.canvas.remove()
  }
}

type MarkerChange = Partial<Pick<ResselMarkerState, 'at' | 'heading' | 'turnsWith' | 'offset'>>

/** A DOM element the engine holds at a place, with the slice of MapLibre's `Marker` the app uses. */
export class ResselMarkerFacade {
  private map: ResselMapFacade | null = null
  private marker: ResselMarker | null = null
  private state: MarkerChange & { at: ResselPosition } = { at: { lon: 0, lat: 0 } }
  private dragListeners: ['drag' | 'dragend', () => void][] = []

  constructor(readonly element: HTMLElement, private readonly draggable = false, private readonly anchor: ResselAnchor = 'center') {}

  attach(engine: ResselMap) {
    this.marker = engine.attach(this.element, {
      stand: 'ground',
      anchor: this.anchor,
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

  setLngLat(place: unknown) {
    return this.set({ at: position(place) })
  }

  getLngLat() {
    return lngLatObject(lngLat(this.state.at))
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

  setOffset(offset: [number, number]) {
    return this.set({ offset })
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
