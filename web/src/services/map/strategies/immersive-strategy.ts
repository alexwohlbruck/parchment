import { ImmersiveMapSettings, ImmersiveMapTilesService } from '@artembobkin/immersive-map'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { ImmersiveMapFacade, ImmersiveMarker } from '@/services/map/strategies/immersive-map-facade'
import { mapEventBus } from '@/lib/event-bus'
import { watchLongPress } from '@/lib/map/interaction/long-press'
import { eventPointerType } from '@/lib/map/interaction/placement-mode'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import { immersiveZoomFromMaplibre } from '@/lib/map/immersive/immersive-camera'
import { translateLayer } from '@/lib/map/immersive/layer-translation'
import { plainClone } from '@/lib/clone'
import { applyParchmentLook, SUN_SHADOW_MIN_ALTITUDE, sunLightDirection } from '@/lib/map/immersive/parchment-theme'
import { themeGlobe, themeShading, themeSky, themeTokens, themeTypography } from '@/lib/map-style/themes'
import { globePalette } from '@/lib/map-style/globe-layers'
import { FALLBACK_CATEGORY_COLORS, type FlavorId, type PlaceCategoryId } from '@/lib/map-style/tokens'
import { flavorShading } from '@/lib/map/lighting/building-shade'
import { sunPosition } from '@/lib/map/lighting/sun-position'
import { mapTime, onMapTimeChange } from '@/services/map/map-time.service'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import {
  type Layer,
  type LngLat,
  type MapSettings,
  type MapStyleId,
  MapProjection,
  MapTheme,
  ShadowMode,
} from '@/types/map.types'

/** Past this zoom the engine always draws extruded buildings; above any zoom the app uses, it draws none. */
const NO_BUILDINGS_ZOOM = 99
const BUILDINGS_ZOOM = 14
/** How often the sun moves on with the clock. */
const SUN_UPDATE_MS = 60_000
const SUN_STEP = Math.PI / 360

interface GeoJSONSourceSpec {
  type: string
  data?: unknown
}

/**
 * ImmersiveMap, a WebGPU engine with a Rust core, as an experimental third
 * engine. It draws its own Protomaps basemap and has no style spec, so the
 * app's MapLibre overlays stay off; trips, plain GeoJSON lines, fills and
 * circles, and DOM markers do draw.
 */
export class ImmersiveStrategy extends MapStrategy {
  declare mapInstance: ImmersiveMapFacade
  private sources = new Map<string, { spec: GeoJSONSourceSpec; revision: number }>()
  private layerSpecs = new Map<string, Layer>()
  private stopLongPress?: () => void
  private stopSun: (() => void)[] = []
  private sunKey = ''

  constructor(container: HTMLElement, options: MapSettings, language?: string) {
    super(container, options)
    const camera = options.camera
    this.mapInstance = new ImmersiveMapFacade(
      container,
      {
        center: (() => {
          const [lng, lat] = resolveMapCenter(camera?.center)
          return { lng, lat }
        })(),
        zoom: camera?.zoom ?? 2,
        bearing: camera?.bearing ?? 0,
        pitch: camera?.pitch ?? 0,
      },
      this.settingsFor(options, language),
    )

    if (import.meta.env.DEV) window.__parchmentMap = this.mapInstance as any

    this.mapInstance.on('load', () => {
      mapEventBus.emit('load', this.mapInstance as any)
      this.stopLongPress = watchLongPress(this.mapInstance.getCanvas() as HTMLElement, point => {
        const lngLat = this.mapInstance.unproject(point)
        if (lngLat) this.emitContextMenu(lngLat, point, 'touch')
      })
    })
    this.mapInstance.on('move', () => mapEventBus.emit('move', this.camera()))
    this.mapInstance.on('moveend', () => mapEventBus.emit('moveend', this.camera()))
    this.mapInstance.on('click', e => this.emitDebouncedClick(e))
    this.mapInstance.on('contextmenu', e => {
      this.emitContextMenu(e.lngLat, e.point, eventPointerType(e.originalEvent))
    })

    const timer = setInterval(() => this.updateSun(), SUN_UPDATE_MS)
    this.stopSun.push(() => clearInterval(timer), onMapTimeChange(() => this.updateSun()))
    this.mapInstance.on('moveend', () => this.updateSun())
  }

  private get flavor(): FlavorId {
    return this.options.theme === MapTheme.DARK ? 'dark' : 'light'
  }

  /** Parchment's palette, air and shadow colour for the map style and flavor in use. */
  private withLook(settings: ImmersiveMapSettings) {
    const flavor = this.flavor
    const style = this.options.mapStyle
    const palette = useCategoryPaletteStore().categoryColors(flavor === 'dark')
    return settings.night(flavor === 'dark').edit(draft => applyParchmentLook(draft, {
      tokens: themeTokens(style, flavor),
      sky: themeSky(style, flavor),
      categoryColors: { ...FALLBACK_CATEGORY_COLORS[flavor], ...palette } as Record<PlaceCategoryId, string>,
      shadowColor: { ...flavorShading(flavor), ...themeShading(style, flavor) }.shadowColor,
      typography: themeTypography(style),
      globe: globePalette(flavor, themeGlobe(style, flavor)),
    }))
  }

  /** The light from where the sun stands over the map at the map's time; no shadows once it has set. */
  private withSun(settings: ImmersiveMapSettings, at: LngLat) {
    const { azimuth, altitude } = sunPosition(mapTime(), at.lat, at.lng)
    const shadows = this.options.shadows !== ShadowMode.OFF && altitude > SUN_SHADOW_MIN_ALTITUDE
    return settings
      .sceneLight({ direction: sunLightDirection(azimuth, altitude) })
      .shadows({ isEnabled: shadows })
  }

  /** Re-lights only once the sun has moved a step, since a pan rarely moves it at all. */
  private updateSun() {
    const at = this.mapInstance.getCenter()
    const { azimuth, altitude } = sunPosition(mapTime(), at.lat, at.lng)
    const key = `${Math.round(azimuth / SUN_STEP)}:${Math.round(altitude / SUN_STEP)}:${this.options.shadows}`
    if (key === this.sunKey) return
    this.sunKey = key
    this.apply(s => this.withSun(s, at))
  }

  /** 3D buildings, with the engine's hosted landmark models standing in for the buildings it has them for. */
  private withBuildings(settings: ImmersiveMapSettings, shown: boolean) {
    return settings
      .buildingExtrusion({ buildingsMinimumZoom: shown ? BUILDINGS_ZOOM : NO_BUILDINGS_ZOOM })
      .modelArchive(shown ? ImmersiveMapTilesService.modelArchiveURL : null)
  }

  private settingsFor(options: MapSettings, language?: string) {
    const [lng, lat] = resolveMapCenter(options.camera?.center)
    const looked = this.withLook(ImmersiveMapSettings.default)
    return this.withSun(this.withBuildings(looked, options.buildings3d !== false), { lng, lat })
      .globe({ isEnabled: options.projection === MapProjection.GLOBE })
      .groundRelief({ isEnabled: !!options.terrain3d })
      .trees({ isEnabled: options.objects3d !== false })
      .labels({ isEnabled: this.labelsShown(options) })
      .labelSettings(language ? { language } : {})
      .attributionSettings({ position: 'bottomCenter', size: 'small' })
  }

  /** The engine has one switch for every kind of label. */
  private labelsShown(options: MapSettings) {
    return options.poiLabels !== false || options.roadLabels !== false || options.placeLabels !== false
  }

  private apply(change: (settings: ImmersiveMapSettings) => ImmersiveMapSettings) {
    void this.mapInstance.setSettings(change)
  }

  setMapTheme(theme: MapTheme) {
    this.options.theme = theme
    this.apply(s => this.withLook(s))
  }

  setMapStyle(styleId: MapStyleId) {
    this.options.mapStyle = styleId
    this.apply(s => this.withLook(s))
  }

  setShadowMode(mode: ShadowMode) {
    this.options.shadows = mode
    this.updateSun()
  }

  setMapProjection(projection: MapProjection) {
    this.options.projection = projection
    this.apply(s => s.globe({ isEnabled: projection === MapProjection.GLOBE }))
  }

  isGlobeRendering() {
    return this.options.projection === MapProjection.GLOBE && this.mapInstance.transition < 1
  }

  setMap3dBuildings(value: boolean) {
    this.apply(s => this.withBuildings(s, value))
  }

  setMap3dObjects(value: boolean) {
    this.apply(s => s.trees({ isEnabled: value }))
  }

  setMap3dTerrain(value: boolean) {
    this.apply(s => s.groundRelief({ isEnabled: value }))
  }

  setPoiLabels(value: boolean) {
    this.setLabels({ poiLabels: value })
  }

  setRoadLabels(value: boolean) {
    this.setLabels({ roadLabels: value })
  }

  setPlaceLabels(value: boolean) {
    this.setLabels({ placeLabels: value })
  }

  private setLabels(change: Partial<MapSettings>) {
    Object.assign(this.options, change)
    const shown = this.labelsShown(this.options)
    this.apply(s => s.labels({ isEnabled: shown }))
  }

  setMapLanguage(locale: string) {
    const language = locale.split('-')[0]
    this.apply(s => s.labelSettings({ language }))
    return false
  }

  protected createMarker(element: HTMLElement) {
    return new ImmersiveMarker(element)
  }

  addMarker(id: string, lngLat: LngLat) {
    this.removeMarker(id)
    const element = document.createElement('div')
    element.style.cssText = `width:14px;height:14px;border-radius:50%;border:2px solid white;background:${this.selectedMarkerColor()}`
    this.markers.set(id, new ImmersiveMarker(element).setLngLat(lngLat).addTo(this.mapInstance))
  }

  addSource(sourceId: string, source: GeoJSONSourceSpec) {
    this.sources.set(sourceId, { spec: source, revision: 0 })
    this.registerSource(sourceId)
  }

  removeSource(sourceId: string) {
    if (!this.sources.delete(sourceId)) return
    this.mapInstance.layers.unregister(sourceId)
  }

  setSourceData(sourceId: string, data: unknown) {
    const source = this.sources.get(sourceId)
    if (!source) return
    source.spec = { ...source.spec, data }
    source.revision++
    this.registerSource(sourceId)
  }

  private registerSource(sourceId: string) {
    const source = this.sources.get(sourceId)!
    if (source.spec.type !== 'geojson' || source.spec.data === undefined) return
    const data = source.spec.data
    this.mapInstance.layers.register(
      sourceId,
      typeof data === 'string'
        ? { geoJSON: new URL(data, location.href) }
        : { geoJSON: data as object, identity: `${sourceId}:${source.revision}` },
    )
  }

  addLayer(layer: Layer, overwrite = false) {
    const configuration: any = plainClone(layer.configuration)
    if (this.layerSpecs.has(configuration.id) && !overwrite) return

    if (typeof configuration.source === 'object') {
      const sourceId = configuration.source.id ?? `${configuration.id}-source`
      if (!this.sources.has(sourceId) || overwrite) this.addSource(sourceId, configuration.source)
      configuration.source = sourceId
    }
    if (typeof configuration.source !== 'string' || !this.sources.has(configuration.source)) return

    const styles = translateLayer(configuration)
    if (!styles) return
    const height = this.container.clientHeight || 1
    const zoomRange = styles.zoomRange?.map(zoom => Math.max(0, immersiveZoomFromMaplibre(zoom, height))) as [number, number] | undefined
    this.mapInstance.layers.upsert({
      id: configuration.id,
      source: configuration.source,
      polygonStyle: styles.polygonStyle,
      polylineStyle: styles.polylineStyle,
      pointStyle: styles.pointStyle,
      isVisible: layer.visible && configuration.layout?.visibility !== 'none',
      ...(zoomRange && { zoomRange: { lowerBound: zoomRange[0], upperBound: zoomRange[1] } }),
    })
    this.layerSpecs.set(configuration.id, layer)
  }

  restyleLayer(layer: Layer) {
    this.addLayer(layer, true)
  }

  removeLayer(layerId: string) {
    if (!this.layerSpecs.delete(layerId)) return
    this.mapInstance.layers.remove(layerId)
  }

  toggleLayerVisibility(layerId: string, visible: boolean) {
    if (!this.layerSpecs.has(layerId)) return
    this.mapInstance.layers.setVisible(layerId, visible)
  }

  /** No basemap pegman or 3D tracking layers exist here to remove. */
  removePegman() {}

  destroy() {
    this.destroyPoiClickHandling()
    this.stopLongPress?.()
    for (const stop of this.stopSun) stop()
    for (const id of [...this.markers.keys()]) this.removeMarker(id)
    this.mapInstance.remove()
  }
}
