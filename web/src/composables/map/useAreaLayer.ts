import { drawnOverlayLayer, withGroundProfiles } from '@/lib/map-elevation/over-buildings'
import { useMapStore } from '@/stores/map/map.store'
import { computed, onUnmounted, watch } from 'vue'
import { useMapOverlay } from '@/services/map/map-overlay.service'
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
  const mapStore = useMapStore()
  const themeStore = useThemeStore()

  const color = computed(
    () => themePrimaryHex(themeStore.themePrimary),
  )

  const overlay = useMapOverlay(() => ({
    sources: { [ids.source]: withGroundProfiles(data()) },
    layers: [
      drawnOverlayLayer({
        id: ids.fill,
        ...AREA_FILL_LAYER_SPEC,
        source: ids.source,
        paint: { ...paint.fill, 'fill-color': color.value },
      }, mapStore.settings.engine),
      drawnOverlayLayer({
        id: ids.line,
        ...AREA_LINE_LAYER_SPEC,
        source: ids.source,
        paint: { ...paint.line, 'line-color': color.value },
      }, mapStore.settings.engine),
    ],
  }))

  const update = () => overlay.setData(ids.source, withGroundProfiles(data()))

  function recolor() {
    overlay.paint('fill-color', { [ids.fill]: color.value })
    overlay.paint('line-color', { [ids.line]: color.value })
  }

  function onStyleLoad() {
    if (!active()) return
    overlay.add()
    update()
  }

  watch(active, on => (on ? (overlay.add(), update()) : overlay.remove()), { immediate: true })
  watch(data, () => {
    if (active()) update()
  })
  watch(color, () => {
    if (active()) recolor()
  })

  mapEventBus.on('style.load', onStyleLoad)
  onUnmounted(() => {
    mapEventBus.off('style.load', onStyleLoad)
    overlay.remove()
  })

  return { color }
}
