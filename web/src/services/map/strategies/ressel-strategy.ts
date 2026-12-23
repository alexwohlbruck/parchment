import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { ResselMapFacade, ResselMarkerFacade } from '@/services/map/strategies/ressel-map-facade'
import { mapEventBus } from '@/lib/event-bus'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import { mapPoiClickPolicy } from '@/lib/map/interaction/map-poi-interaction'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import type { ResselHit, ResselLook, ResselModule, ScreenPoint } from '@/types/ressel.types'
import {
  type LngLat,
  type MapSettings,
  type MapStyleId,
  MapProjection,
  MapTheme,
  ShadowMode,
} from '@/types/map.types'

interface ResselStrategyOptions {
  module: ResselModule
  settings: MapSettings
  /** Where the map's data is served, without a trailing slash. */
  tileRoot: string
  language?: string
  onFailure: () => void
}

/**
 * Ressel, an experimental engine that draws its own look of Barrelman's data.
 * It has no style spec, so the app's style-layer overlays stay off; the
 * basemap, place taps and DOM markers work.
 */
export class ResselStrategy extends MapStrategy {
  declare mapInstance: ResselMapFacade

  constructor(container: HTMLElement, { module, settings, tileRoot, language, onFailure }: ResselStrategyOptions) {
    super(container, settings)
    const camera = settings.camera
    const [lng, lat] = resolveMapCenter(camera?.center)
    this.mapInstance = new ResselMapFacade(container, module, {
      fetch: (address, init) => fetch(`${tileRoot}/${address}`, init),
      camera: {
        center: { lng, lat },
        zoom: camera?.zoom ?? 2,
        bearing: camera?.bearing ?? 0,
        pitch: camera?.pitch ?? 0,
      },
      look: this.look(),
      language: language ? [language, 'local'] : ['local'],
    })

    if (import.meta.env.DEV) window.__parchmentMap = this.mapInstance as any

    this.mapInstance.on('load', () => {
      this.applyLook()
      mapEventBus.emit('load', this.mapInstance as any)
    })
    this.mapInstance.on('error', onFailure)
    this.mapInstance.on('move', () => mapEventBus.emit('move', this.camera()))
    this.mapInstance.on('moveend', () => mapEventBus.emit('moveend', this.camera()))
    this.mapInstance.on('rotateend', () => mapEventBus.emit('rotateend', this.camera()))
    this.mapInstance.on('tap', event => this.tapped(event))
    this.mapInstance.on('contextmenu', ({ lngLat, point, pointer }) => this.emitContextMenu(lngLat, point, pointer))
  }

  private tapped({ hits, lngLat, point }: { hits: ResselHit[]; lngLat: LngLat; point: ScreenPoint }) {
    const tools = useMapToolsStore()
    const takesPlaces = mapPoiClickPolicy.enabled && !tools.rawClickCapture && tools.activeTool !== 'measure'
    const place = takesPlaces ? hits.find(hit => hit.kind === 'place' && hit.osm) : undefined
    mapEventBus.emit('click', {
      lngLat,
      point,
      ...(place && { poi: { poiType: place.osm!.type, osmId: place.osm!.id, name: place.name } }),
    })
  }

  private look(): ResselLook {
    const { options } = this
    return {
      theme: options.mapStyle,
      dark: options.theme === MapTheme.DARK,
      globe: options.projection === MapProjection.GLOBE,
      buildings: options.buildings3d !== false,
      objects: options.objects3d !== false,
      terrain: !!options.terrain3d,
      shadows: options.shadows !== ShadowMode.OFF,
      labels: {
        places: options.poiLabels !== false,
        roads: options.roadLabels !== false,
        settlements: options.placeLabels !== false,
        transit: options.transitLabels !== false,
      },
    }
  }

  private applyLook() {
    this.mapInstance.engine?.setLook(this.look())
  }

  private change(change: Partial<MapSettings>) {
    Object.assign(this.options, change)
    this.applyLook()
  }

  setMapTheme(theme: MapTheme) { this.change({ theme }) }
  setMapStyle(mapStyle: MapStyleId) { this.change({ mapStyle }) }
  setMapProjection(projection: MapProjection) { this.change({ projection }) }
  setMap3dBuildings(buildings3d: boolean) { this.change({ buildings3d }) }
  setMap3dObjects(objects3d: boolean) { this.change({ objects3d }) }
  setMap3dTerrain(terrain3d: boolean) { this.change({ terrain3d }) }
  setShadowMode(shadows: ShadowMode) { this.change({ shadows }) }
  setPoiLabels(poiLabels: boolean) { this.change({ poiLabels }) }
  setRoadLabels(roadLabels: boolean) { this.change({ roadLabels }) }
  setPlaceLabels(placeLabels: boolean) { this.change({ placeLabels }) }
  setTransitLabels(transitLabels: boolean) { this.change({ transitLabels }) }

  setMapLanguage(locale: string) {
    this.mapInstance.engine?.setLanguage([locale.split('-')[0], 'local'])
    return false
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
    for (const id of [...this.markers.keys()]) this.removeMarker(id)
    this.mapInstance.remove()
  }
}
