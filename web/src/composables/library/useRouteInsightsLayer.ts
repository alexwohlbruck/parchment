import { onUnmounted, watch } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { mapEventBus } from '@/lib/event-bus'
import type { LngLatPair } from '@/lib/directions/route-track'

const PROFILE_SOURCE = 'route-insights-profile'
const PROFILE_LAYER = 'route-insights-profile'
const HIGHLIGHT_SOURCE = 'route-insights-highlight'
const HIGHLIGHT_LAYER = 'route-insights-highlight'
const HOVER_SOURCE = 'route-insights-hover'
const HOVER_LAYER = 'route-insights-hover'
// The builder's line layers, so the profile sits on its line but under its direction chevrons.
const BUILDER_CASE_LAYER = 'route-builder-line-case'
const BUILDER_SYMBOL_LAYER = 'route-builder-line-oneway'

export interface RouteInsightsLayerOptions {
  geometry: () => LngLatPair[]
  /** A `line-gradient` expression over the line, or null to leave the route's own colour showing. */
  gradient: () => unknown[] | null
  /** The part of the line to pick out, e.g. a selected climb. */
  highlight: () => LngLatPair[] | null
  hoverPoint: () => LngLatPair | null
  color: () => string
}

const line = (coordinates: LngLatPair[]) => ({
  type: 'Feature' as const,
  properties: {},
  geometry: { type: 'LineString' as const, coordinates },
})

const empty = { type: 'FeatureCollection' as const, features: [] }

/** The route's analysis drawn on the map: its line coloured by profile, a picked-out stretch and the chart's hover point. */
export function useRouteInsightsLayer(options: RouteInsightsLayerOptions) {
  const mapService = useMapService()
  let orderFrame: number | null = null

  function mapInstance() {
    const map = mapService.mapStrategy?.mapInstance
    return map && map.getStyle() ? map : null
  }

  function setSource(id: string, data: unknown, lineMetrics = false) {
    const map = mapInstance()
    if (!map) return
    const source = map.getSource(id) as { setData: (data: unknown) => void } | undefined
    if (source) source.setData(data)
    else map.addSource(id, { type: 'geojson', data, ...(lineMetrics && { lineMetrics: true }) } as never)
  }

  function ensureLayers() {
    const map = mapInstance()
    if (!map) return
    if (!map.getSource(HIGHLIGHT_SOURCE)) setSource(HIGHLIGHT_SOURCE, empty)
    if (!map.getSource(HOVER_SOURCE)) setSource(HOVER_SOURCE, empty)
    if (!map.getSource(PROFILE_SOURCE)) setSource(PROFILE_SOURCE, empty, true)
    const missing = [HIGHLIGHT_LAYER, PROFILE_LAYER, HOVER_LAYER].some(id => !map.getLayer(id))
    if (!missing) return
    if (!map.getLayer(HIGHLIGHT_LAYER)) {
      map.addLayer({
        id: HIGHLIGHT_LAYER,
        type: 'line',
        source: HIGHLIGHT_SOURCE,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': options.color(), 'line-width': 16, 'line-opacity': 0.3, 'line-blur': 1 },
      } as never)
    }
    if (!map.getLayer(PROFILE_LAYER)) {
      map.addLayer({
        id: PROFILE_LAYER,
        type: 'line',
        source: PROFILE_SOURCE,
        layout: { 'line-join': 'round', 'line-cap': 'round', visibility: 'none' },
        paint: { 'line-width': 5 },
      } as never)
    }
    if (!map.getLayer(HOVER_LAYER)) {
      map.addLayer({
        id: HOVER_LAYER,
        type: 'circle',
        source: HOVER_SOURCE,
        paint: {
          'circle-radius': 6,
          'circle-color': '#ffffff',
          'circle-stroke-color': options.color(),
          'circle-stroke-width': 3,
          'circle-pitch-alignment': 'map',
        },
      } as never)
    }
    scheduleOrder()
  }

  /** The builder re-adds its line whenever it redraws, so restack after it has. */
  function scheduleOrder() {
    if (orderFrame !== null) return
    orderFrame = requestAnimationFrame(() => {
      orderFrame = null
      const map = mapInstance()
      if (!map) return
      const below = (id: string) => (map.getLayer(id) ? id : undefined)
      if (map.getLayer(HIGHLIGHT_LAYER)) map.moveLayer(HIGHLIGHT_LAYER, below(BUILDER_CASE_LAYER))
      if (map.getLayer(PROFILE_LAYER)) map.moveLayer(PROFILE_LAYER, below(BUILDER_SYMBOL_LAYER))
      if (map.getLayer(HOVER_LAYER)) map.moveLayer(HOVER_LAYER)
    })
  }

  function renderProfile() {
    const geometry = options.geometry()
    const gradient = options.gradient()
    ensureLayers()
    setSource(PROFILE_SOURCE, geometry.length > 1 ? line(geometry) : empty)
    const map = mapInstance()
    if (!map?.getLayer(PROFILE_LAYER)) return
    scheduleOrder()
    if (gradient && geometry.length > 1) {
      map.setPaintProperty(PROFILE_LAYER, 'line-gradient', gradient as never)
      map.setLayoutProperty(PROFILE_LAYER, 'visibility', 'visible')
    } else {
      map.setLayoutProperty(PROFILE_LAYER, 'visibility', 'none')
    }
  }

  function renderHighlight() {
    const stretch = options.highlight()
    ensureLayers()
    setSource(HIGHLIGHT_SOURCE, stretch && stretch.length > 1 ? line(stretch) : empty)
  }

  function renderHover() {
    const point = options.hoverPoint()
    ensureLayers()
    setSource(HOVER_SOURCE, point
      ? { type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: point } }
      : empty)
  }

  function recolor() {
    const map = mapInstance()
    if (!map) return
    if (map.getLayer(HIGHLIGHT_LAYER)) map.setPaintProperty(HIGHLIGHT_LAYER, 'line-color', options.color())
    if (map.getLayer(HOVER_LAYER)) map.setPaintProperty(HOVER_LAYER, 'circle-stroke-color', options.color())
  }

  function renderAll() {
    if (!mapInstance()) return
    renderHighlight()
    renderHover()
    renderProfile()
  }

  function remove() {
    const map = mapInstance()
    if (!map) return
    for (const id of [HOVER_LAYER, PROFILE_LAYER, HIGHLIGHT_LAYER]) if (map.getLayer(id)) map.removeLayer(id)
    for (const id of [HOVER_SOURCE, PROFILE_SOURCE, HIGHLIGHT_SOURCE]) if (map.getSource(id)) map.removeSource(id)
  }

  watch([options.geometry, options.gradient], renderProfile, { immediate: true })
  watch(options.highlight, renderHighlight, { immediate: true })
  watch(options.hoverPoint, renderHover, { immediate: true })
  watch(options.color, recolor)

  mapEventBus.on('style.load', renderAll)
  onUnmounted(() => {
    mapEventBus.off('style.load', renderAll)
    if (orderFrame !== null) cancelAnimationFrame(orderFrame)
    remove()
  })
}
