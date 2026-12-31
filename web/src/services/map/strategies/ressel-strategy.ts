import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { ResselMapFacade, ResselMarkerFacade } from '@/services/map/strategies/ressel-map-facade'
import { ResselGuidanceRoute, ResselGuidanceVehicle } from '@/services/guidance/ressel-guidance'
import { bicyclePart, ResselBicycleLayers } from '@/services/map/strategies/ressel-bicycles'
import { floorFocus } from '@/lib/indoor/ressel-floors'
import type { FloorRequest } from '@/lib/indoor/indoor-venue'
import { mapEventBus } from '@/lib/event-bus'
import { onViewSettled } from '@/lib/map/camera/view-settled'
import type { NavRoute } from '@/lib/guidance/nav-route'
import { maplibreOverlayConfiguration } from '@/lib/layers/overlay-layers'
import { createPegmanLayers, updatePegmanData } from '@/lib/street-view/pegman'
import { getThemeColorHex } from '@/lib/color/theme-color'
import { savedForRessel } from '@/services/offline/saved-tile.service'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import { mapPoiClickPolicy } from '@/lib/map/interaction/map-poi-interaction'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import type { ResselHit, ResselLook, ResselModule, ResselNameGroup, ResselOptions, ResselRequest, ScreenPoint } from '@/types/ressel.types'
import { resselImagery } from '@/lib/imagery/ressel-imagery'
import type { ImagerySource } from '@/lib/imagery/imagery-stack'
import type { StyleLayer } from '@/lib/map/ressel/overlay-look'
import { isMapTimeLive, mapHasTime, mapTime, onMapTimeChange } from '@/services/map/map-time.service'
import { registerPoiBadges, type BadgeHost } from '@/lib/map-style/poi-badge'
import {
  type Basemap,
  type Layer,
  LayerType,
  type LngLat,
  MapProjection,
  type MapSettings,
  type MapStyleId,
  MapTheme,
  type MapillaryImage,
  type Pegman,
  ShadowMode,
} from '@/types/map.types'

/** Seconds from one step of the time slider to the next. */
const SLIDER_GLIDE = 0.2

interface ResselStrategyOptions {
  module: ResselModule
  settings: MapSettings
  /** What satellite and hybrid draw, top first. */
  imagery: readonly ImagerySource[]
  /** Where the map's data is served, without a trailing slash. */
  tileRoot: string
  language?: string
  /** Bearings a turn may snap to there, by the settings of that moment. */
  snapBearings: (center: LngLat) => number[]
  onFailure: () => void
}

const lookOf = ({ mapStyle, theme, projection }: MapSettings): ResselLook => ({
  theme: mapStyle,
  dark: theme === MapTheme.DARK,
  shape: projection === MapProjection.GLOBE ? 'auto' : 'flat',
})

/** Without a photo to draw, the engine keeps its own map. */
function basemapOf(basemap: Basemap, stack: readonly ImagerySource[]): Pick<ResselLook, 'basemap' | 'imagery'> {
  const imagery = basemap === 'standard' ? [] : resselImagery(stack)
  return imagery.length ? { basemap, imagery } : { basemap: 'standard' }
}

const PLACE_NAMES: ResselNameGroup[] = ['places', 'nature']
const ROAD_NAMES: ResselNameGroup[] = ['roads', 'routes']
const TRANSIT_NAMES: ResselNameGroup[] = ['transport', 'airports']
const POI_NAMES: ResselNameGroup[] = ['food', 'shops', 'culture', 'health', 'outdoors', 'education', 'lodging', 'civic', 'other']

const GUIDING_NAMES = Object.fromEntries([...POI_NAMES, ...TRANSIT_NAMES].map(group => [group, false]))

/**
 * Without a network, what a saved area holds. Some hosts answer for a missing file
 * with the app's own page, which the engine would take for the file.
 */
const fetchForEngine = (tileRoot: string) => async ({ url, signal, priority }: ResselRequest) => {
  let response: Response
  try {
    response = await fetch(url, { signal, priority, credentials: 'omit' })
  } catch (error) {
    const saved = signal?.aborted ? undefined : await savedForRessel(tileRoot, url)
    if (!saved) throw error
    return saved
  }
  return response.headers.get('content-type')?.startsWith('text/html') ? new Response(null, { status: 404 }) : response
}

/** What the engine opens with, for the app's settings. `tileRoot` has no trailing slash. */
export function resselOptions(settings: MapSettings, tileRoot: string, language?: string): ResselOptions {
  const { camera } = settings
  const [lon, lat] = resolveMapCenter(camera?.center)
  return {
    fetch: fetchForEngine(tileRoot),
    tiles: tileRoot,
    camera: {
      center: { lon, lat },
      zoom: camera?.zoom ?? 2,
      bearing: camera?.bearing ?? 0,
      pitch: camera?.pitch ?? 0,
    },
    look: lookOf(settings),
    language: language ? [language, 'local'] : ['local'],
    pins: false,
  }
}

/**
 * Ressel, an experimental engine that draws its own look of Barrelman's data.
 * The app's own layers are its overlays; people's layers and
 * canvases go to it as MapLibre style layers.
 */
export class ResselStrategy extends MapStrategy {
  declare mapInstance: ResselMapFacade
  /** Null on an engine without a bicycle layer, which draws the library's instead. */
  private bicycles: ResselBicycleLayers | null = null
  private ownLayers = new Map<string, Layer>()
  private shown: NonNullable<ResselLook['show']> = {}
  private terrain?: boolean
  private sunByTime: boolean
  private imagery: readonly ImagerySource[]
  private transitNames = true
  /** Off while the transit network draws its own stops. */
  private basemapStops = true
  private stopViewSettled: () => void
  private stopTime: (() => void) | null = null
  private guiding = false
  private guided: ResselGuidanceRoute | null = null
  private applying: Promise<void> | null = null

  constructor(container: HTMLElement, { module, settings, imagery, tileRoot, language, snapBearings, onFailure }: ResselStrategyOptions) {
    super(container, settings)
    this.imagery = imagery
    this.sunByTime = settings.sunByTime ?? true
    const options = resselOptions(settings, tileRoot, language)
    this.mapInstance = new ResselMapFacade(container, module, {
      ...options,
      look: { ...options.look, ...basemapOf(settings.basemap, imagery), ...(!this.sunByTime && { light: null }) },
      // North is one of the app's bearings, so that its setting counts at once.
      gestures: { snapNorth: 0, snapBearings: ({ lon, lat }) => snapBearings({ lng: lon, lat }) },
    })

    registerPoiBadges(this.mapInstance as unknown as BadgeHost)

    if (import.meta.env.DEV) window.__parchmentMap = this.mapInstance as any

    this.mapInstance.on('load', () => {
      this.followTime()
      void this.applyLook()
      const { bicycles, indoor } = this.mapInstance.engine!
      if (bicycles) this.bicycles = new ResselBicycleLayers(bicycles)
      indoor?.on('change', state => mapEventBus.emit('indoor', floorFocus(state)))
      mapEventBus.emit('load', this.mapInstance as any)
      if (this.mapInstance.overlays) mapEventBus.emit('overlays.ready', this.mapInstance as any)
    })
    this.mapInstance.on('error', onFailure)
    this.mapInstance.on('move', () => mapEventBus.emit('move', this.camera()))
    this.stopViewSettled = onViewSettled(this.mapInstance as any, () => mapEventBus.emit('moveend', this.camera()))
    this.mapInstance.on('rotateend', () => mapEventBus.emit('rotateend', this.camera()))
    this.mapInstance.on('tap', event => this.tapped(event))
    this.mapInstance.on('click', 'mapillary-image', event => {
      if (useMapToolsStore().rawClickCapture) return
      const image = event.features[0].properties as MapillaryImage
      if (!this.dispatchPoiClick(event, () => mapEventBus.emit('click:mapillary-image', { lngLat: event.lngLat, point: event.point, image }))) return
      event.originalEvent.stopPropagation()
    })
    this.mapInstance.on('mouseenter', 'mapillary-image', () => {
      if (!useMapToolsStore().rawClickCapture && mapPoiClickPolicy.enabled) this.mapInstance.canvas.style.cursor = 'pointer'
    })
    this.mapInstance.on('mouseleave', 'mapillary-image', () => {
      if (!useMapToolsStore().rawClickCapture) this.mapInstance.canvas.style.cursor = ''
    })
    this.mapInstance.on('contextmenu', ({ lngLat, point, pointer }) => this.emitContextMenu(lngLat, point, pointer))
  }

  /** The engine tells a tap only once no double tap or zoom can follow it, so nothing waits here again. */
  private tapped({ hits, lngLat, point }: { hits: ResselHit[]; lngLat: LngLat; point: ScreenPoint }) {
    const tools = useMapToolsStore()
    // The engine goes into a venue shown from outside by itself, and nothing else answers that tap.
    const { venue, floor } = this.mapInstance.engine?.indoor?.state ?? {}
    if (venue && floor === null && hits[0] && venue.buildings.includes(hits[0].key)) return
    const takesPlaces = mapPoiClickPolicy.enabled && !tools.rawClickCapture && tools.activeTool !== 'measure'
    const place = takesPlaces ? hits.find(hit => hit.kind === 'place' && hit.osm) : undefined
    mapEventBus.emit('click', {
      lngLat,
      point,
      ...(place && { poi: { poiType: place.osm!.type, osmId: place.osm!.id, name: place.name } }),
    })
  }

  /** Changes made together reach the engine as one. */
  private applyLook(): Promise<void> {
    return this.applying ??= Promise.resolve().then(() => {
      this.applying = null
      return this.mapInstance.engine?.setLook({
        ...lookOf(this.options),
        ...basemapOf(this.options.basemap, this.imagery),
        show: this.guiding ? { ...this.shown, names: { ...this.shown.names, ...GUIDING_NAMES } } : this.shown,
        ...(this.terrain !== undefined && { terrain: this.terrain }),
        ...(this.mapInstance.engine.time && { light: this.sunByTime ? 'time' : null, seasons: false }),
      })
    })
  }

  guidanceRoute(route: NavRoute) {
    return this.guided = new ResselGuidanceRoute(this.mapInstance, route)
  }

  guidanceVehicle() {
    return new ResselGuidanceVehicle(this.mapInstance, () => this.guided?.line ?? null)
  }

  muteForGuidance(muted: boolean) {
    this.guiding = muted
    void this.applyLook()
    return true
  }

  /** The app's time is the only one set, so the engine is never listened to. */
  private followTime() {
    const { time } = this.mapInstance.engine!
    if (!time) return
    mapHasTime.value = true
    if (!isMapTimeLive()) void time.set(mapTime())
    this.stopTime = onMapTimeChange(chosen => void (chosen ? time.set(chosen, { seconds: SLIDER_GLIDE }) : time.set(null)))
  }

  private show(change: NonNullable<ResselLook['show']>) {
    this.shown = { ...this.shown, ...change }
    void this.applyLook()
  }

  private showNames(groups: ResselNameGroup[], visible: boolean) {
    this.show({ names: { ...this.shown.names, ...Object.fromEntries(groups.map(group => [group, visible])) } })
  }

  setPoiLabels(value: boolean) {
    this.showNames(POI_NAMES, value)
  }

  setRoadLabels(value: boolean) {
    this.showNames(ROAD_NAMES, value)
  }

  setTransitLabels(value: boolean) {
    this.transitNames = value
    this.showTransitNames()
  }

  setBasemapTransitPoisVisible(visible: boolean) {
    this.basemapStops = visible
    this.showTransitNames()
  }

  private showTransitNames() {
    this.show({ names: { ...this.shown.names, airports: this.transitNames, transport: this.transitNames && this.basemapStops } })
  }

  setPlaceLabels(value: boolean) {
    this.showNames(PLACE_NAMES, value)
  }

  setMap3dBuildings(value: boolean) {
    this.show({ buildings: value, facades: value, landmarks: value })
  }

  setMap3dObjects(value: boolean) {
    this.show({ trees: value })
  }

  setShadowMode(mode: ShadowMode) {
    this.show({ shadows: mode !== ShadowMode.OFF })
  }

  override setSunByTime(value: boolean) {
    if (value === this.sunByTime) return
    this.sunByTime = value
    void this.applyLook()
  }

  override setHillshade(value: boolean) {
    this.show({ shading: value })
  }

  setMap3dTerrain(value: boolean) {
    this.terrain = value
    void this.applyLook()
  }

  setMapTheme(theme: MapTheme) {
    if (theme === this.options.theme) return
    this.options.theme = theme
    this.relightLayers()
    void this.applyLook().then(() => {
      if (this.mapInstance.engine) mapEventBus.emit('restyle', this.mapInstance as any)
    })
  }

  setMapStyle(mapStyle: MapStyleId) {
    this.options.mapStyle = mapStyle
    void this.applyLook()
  }

  setBasemap(basemap: Basemap) {
    this.options.basemap = basemap
    void this.applyLook()
  }

  setSatelliteImagery(stack: readonly ImagerySource[]) {
    if (JSON.stringify(stack) === JSON.stringify(this.imagery)) return
    this.imagery = stack
    if (this.options.basemap !== 'standard') void this.applyLook()
  }

  setMapProjection(projection: MapProjection) {
    this.options.projection = projection
    void this.applyLook()
  }

  setIndoorMaps(value: boolean) {
    this.mapInstance.whenUp(({ indoor }) => (value ? indoor?.show() : indoor?.hide()))
  }

  setIndoorLevel(level: number | null) {
    this.mapInstance.engine?.indoor?.setFloor(level)
  }

  requestIndoorLevel(request: FloorRequest | null) {
    this.mapInstance.whenUp(({ indoor }) => indoor?.follow(request?.level == null ? null : { key: request.key, floor: request.level }))
  }

  setBasemapGroup(name: string, visible: boolean) {
    if (name === 'cycling') this.bicycles?.showStreets(visible)
  }

  setMapLanguage(locale: string) {
    this.mapInstance.engine?.setLanguage([locale.split('-')[0], 'local'])
    return false
  }

  addSource(id: string, source: { type?: string; data?: unknown }) {
    if (this.mapInstance.styled) this.mapInstance.styled.addSource(id, source)
    else this.mapInstance.addSource(id, source)
  }

  /** The layer without Mapbox-only expressions, which stand for the light of the theme. */
  private layerSpec(layer: Layer, dark = this.options.theme === MapTheme.DARK) {
    return maplibreOverlayConfiguration(layer, { dark, primary: () => getThemeColorHex('text-primary') }) as unknown as StyleLayer
  }

  /** Repaints what differs between light and dark, and leaves what services have painted since. */
  private relightLayers() {
    const dark = this.options.theme === MapTheme.DARK
    for (const [id, layer] of this.ownLayers) {
      // In the app's own colour, which has changed by now.
      if (layer.type === LayerType.STREET_VIEW) {
        this.restyleLayer(layer)
        continue
      }
      const before = this.layerSpec(layer, !dark).paint as Record<string, unknown> | undefined
      for (const [property, value] of Object.entries(this.layerSpec(layer, dark).paint ?? {})) {
        if (JSON.stringify(value) !== JSON.stringify(before?.[property])) this.mapInstance.setPaintProperty(id, property, value)
      }
    }
  }

  addLayer(layer: Layer, overwrite = false) {
    const part = this.bicycles && bicyclePart(layer)
    if (part) {
      if (overwrite || !this.bicycles!.has(layer.configuration.id)) this.bicycles!.add(layer.configuration.id, part, layer.visible !== false)
      return
    }
    const map = this.mapInstance
    const { slot: _, ...spec } = this.layerSpec(layer) as StyleLayer & { slot?: string }
    const source: unknown = spec.source
    if (source && typeof source === 'object') {
      const { id, ...options } = source as { id: string }
      if (overwrite || !map.getSource(id)) this.addSource(id, options)
      spec.source = id
    }
    if (!map.getSource(spec.source)) return
    if (map.getLayer(spec.id)) {
      if (!overwrite) return
      map.removeLayer(spec.id)
    }
    this.ownLayers.set(spec.id, layer)
    if (map.styled?.getSource(spec.source)) return map.styled.addLayer(spec, layer.visible !== false)
    map.addLayer(spec)
    if (layer.visible === false) this.toggleLayerVisibility(spec.id, false)
  }

  override restyleLayer(layer: Layer) {
    const { id, layout = {}, paint = {} } = this.layerSpec(layer)
    if (!this.ownLayers.has(id) || !this.mapInstance.getLayer(id)) return
    this.ownLayers.set(id, layer)
    for (const [property, value] of Object.entries(layout)) this.mapInstance.setLayoutProperty(id, property, value)
    for (const [property, value] of Object.entries(paint)) this.mapInstance.setPaintProperty(id, property, value)
  }

  removeLayer(id: string) {
    if (this.bicycles?.has(id)) return this.bicycles.remove(id)
    this.ownLayers.delete(id)
    this.mapInstance.removeLayer(id)
  }

  toggleLayerVisibility(id: string, visible: boolean) {
    if (this.bicycles?.has(id)) return this.bicycles.show(id, visible)
    this.mapInstance.setLayoutProperty(id, 'visibility', visible ? 'visible' : 'none')
  }

  override setPegman(pegman: Pegman) {
    const map = this.mapInstance
    if (!map.getSource('pegman')) createPegmanLayers(map, false)
    ;(map.getSource('pegman') as { setData?(data: unknown): void } | undefined)?.setData?.(updatePegmanData({ ...pegman, visible: true }))
  }

  protected createMarker(element: HTMLElement, draggable: boolean) {
    return new ResselMarkerFacade(element, draggable)
  }

  addMarker(id: string, lngLat: LngLat) {
    this.removeMarker(id)
    const element = document.createElement('div')
    element.style.cssText = `width:14px;height:14px;border-radius:50%;border:2px solid white;background:${this.selectedMarkerColor()}`
    this.markers.set(id, new ResselMarkerFacade(element).setLngLat(lngLat).addTo(this.mapInstance))
  }

  destroy() {
    this.stopViewSettled()
    if (this.stopTime) {
      this.stopTime()
      mapHasTime.value = false
    }
    for (const id of [...this.markers.keys()]) this.removeMarker(id)
    this.mapInstance.remove()
  }
}
