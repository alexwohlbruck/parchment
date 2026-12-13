import { ImmersiveMapSettings } from '@artembobkin/immersive-map'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { ImmersiveMapFacade, ImmersiveMarker } from '@/services/map/strategies/immersive-map-facade'
import { mapEventBus } from '@/lib/event-bus'
import { watchLongPress } from '@/lib/map/interaction/long-press'
import { eventPointerType } from '@/lib/map/interaction/placement-mode'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import { immersiveZoomFromMaplibre } from '@/lib/map/immersive/immersive-camera'
import { translateLayer } from '@/lib/map/immersive/layer-translation'
import { plainClone } from '@/lib/clone'
import {
  type Layer,
  type LngLat,
  type MapSettings,
  MapProjection,
  MapTheme,
} from '@/types/map.types'

/** Past this zoom the engine always draws extruded buildings; above any zoom the app uses, it draws none. */
const NO_BUILDINGS_ZOOM = 99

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
  }

  private settingsFor(options: MapSettings, language?: string) {
    return ImmersiveMapSettings.default
      .night(options.theme === MapTheme.DARK)
      .globe({ isEnabled: options.projection === MapProjection.GLOBE })
      .buildingExtrusion({ buildingsMinimumZoom: options.buildings3d === false ? NO_BUILDINGS_ZOOM : undefined })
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
    this.apply(s => s.night(theme === MapTheme.DARK))
  }

  setMapProjection(projection: MapProjection) {
    this.options.projection = projection
    this.apply(s => s.globe({ isEnabled: projection === MapProjection.GLOBE }))
  }

  isGlobeRendering() {
    return this.options.projection === MapProjection.GLOBE && this.mapInstance.transition < 1
  }

  setMap3dBuildings(value: boolean) {
    this.apply(s => s.buildingExtrusion({ buildingsMinimumZoom: value ? 14 : NO_BUILDINGS_ZOOM }))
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
    for (const id of [...this.markers.keys()]) this.removeMarker(id)
    this.mapInstance.remove()
  }
}
