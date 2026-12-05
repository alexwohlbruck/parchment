import { drawnOverlayLayer, withGroundProfiles } from '@/lib/map-elevation/over-buildings'
import { useMapStore } from '@/stores/map/map.store'
import { computed, onUnmounted, watch } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { useThemeStore } from '@/stores/theme.store'
import { mapEventBus } from '@/lib/event-bus'
import { themePrimaryHex } from '@/lib/color/theme-color'
import { AREA_FILL_LAYER_SPEC, AREA_LINE_LAYER_SPEC } from '@/lib/layers/tool-layers'

export interface AreaLayerIds {
  source: string
  fill: string
  line: string
}

export interface AreaLayerPaint {
  fill: Record<string, unknown>
  line: Record<string, unknown>
}

const DEFAULT_PAINT: AreaLayerPaint = {
  fill: AREA_FILL_LAYER_SPEC.paint,
  line: AREA_LINE_LAYER_SPEC.paint,
}

/**
 * Polygons painted in the theme colour while `active` holds. By default each
 * feature shades itself through an `opacity` property. Layers are restored
 * after a basemap swap, which drops them.
 */
export function useAreaLayer(
  ids: AreaLayerIds,
  active: () => boolean,
  data: () => GeoJSON.Feature | GeoJSON.FeatureCollection,
  paint: AreaLayerPaint = DEFAULT_PAINT,
) {
  const mapService = useMapService()
  const mapStore = useMapStore()
  const themeStore = useThemeStore()

  const color = computed(
    () => themePrimaryHex(themeStore.themePrimary),
  )

  function mapInstance() {
    const map = mapService.mapStrategy?.mapInstance
    return map && map.getStyle() ? map : null
  }

  function add() {
    const map = mapInstance()
    if (!map || map.getSource(ids.source)) return
    map.addSource(ids.source, { type: 'geojson', data: withGroundProfiles(data()) })
    map.addLayer(drawnOverlayLayer({
      id: ids.fill,
      ...AREA_FILL_LAYER_SPEC,
      source: ids.source,
      paint: { ...paint.fill, 'fill-color': color.value },
    }, mapStore.settings.engine))
    map.addLayer(drawnOverlayLayer({
      id: ids.line,
      ...AREA_LINE_LAYER_SPEC,
      source: ids.source,
      paint: { ...paint.line, 'line-color': color.value },
    }, mapStore.settings.engine))
  }

  function remove() {
    const map = mapInstance()
    if (!map) return
    if (map.getLayer(ids.line)) map.removeLayer(ids.line)
    if (map.getLayer(ids.fill)) map.removeLayer(ids.fill)
    if (map.getSource(ids.source)) map.removeSource(ids.source)
  }

  function update() {
    const source = mapInstance()?.getSource(ids.source) as
      | { setData: (data: unknown) => void }
      | undefined
    source?.setData(withGroundProfiles(data()))
  }

  function recolor() {
    const map = mapInstance()
    if (!map) return
    if (map.getLayer(ids.fill)) map.setPaintProperty(ids.fill, 'fill-color', color.value)
    if (map.getLayer(ids.line)) map.setPaintProperty(ids.line, 'line-color', color.value)
  }

  function onStyleLoad() {
    if (!active()) return
    add()
    update()
  }

  watch(active, on => (on ? (add(), update()) : remove()), { immediate: true })
  watch(data, () => {
    if (active()) update()
  })
  watch(color, () => {
    if (active()) recolor()
  })

  mapEventBus.on('style.load', onStyleLoad)
  onUnmounted(() => {
    mapEventBus.off('style.load', onStyleLoad)
    remove()
  })

  return { color }
}
