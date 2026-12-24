import { onUnmounted, watch } from 'vue'
import { useMapOverlay } from '@/services/map/map-overlay.service'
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
  let orderFrame: number | null = null

  const lineData = (coordinates: LngLatPair[] | null) =>
    coordinates && coordinates.length > 1 ? line(coordinates) : empty

  function hoverData() {
    const point = options.hoverPoint()
    return point ? { type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: point } } : empty
  }

  const overlay = useMapOverlay(() => ({
    sources: {
      [HIGHLIGHT_SOURCE]: lineData(options.highlight()),
      [HOVER_SOURCE]: hoverData(),
      [PROFILE_SOURCE]: lineData(options.geometry()),
    },
    gradientSources: [PROFILE_SOURCE],
    layers: [
      {
        id: HIGHLIGHT_LAYER,
        type: 'line',
        source: HIGHLIGHT_SOURCE,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': options.color(), 'line-width': 16, 'line-opacity': 0.3, 'line-blur': 1 },
      },
      {
        id: PROFILE_LAYER,
        type: 'line',
        source: PROFILE_SOURCE,
        layout: { 'line-join': 'round', 'line-cap': 'round', visibility: 'none' },
        paint: { 'line-width': 5 },
      },
      {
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
      },
    ],
  }))

  /** The builder re-adds its line whenever it redraws, so restack after it has. */
  function scheduleOrder() {
    if (orderFrame !== null) return
    orderFrame = requestAnimationFrame(() => {
      orderFrame = null
      overlay.moveBelow(HIGHLIGHT_LAYER, BUILDER_CASE_LAYER)
      overlay.moveBelow(PROFILE_LAYER, BUILDER_SYMBOL_LAYER)
      overlay.moveBelow(HOVER_LAYER)
    })
  }

  function renderProfile() {
    const geometry = options.geometry()
    const gradient = options.gradient()
    overlay.add()
    overlay.setData(PROFILE_SOURCE, lineData(geometry))
    scheduleOrder()
    const shown = !!gradient && geometry.length > 1
    if (shown) overlay.paint('line-gradient', { [PROFILE_LAYER]: gradient })
    overlay.show(PROFILE_LAYER, shown)
  }

  function renderHighlight() {
    overlay.add()
    overlay.setData(HIGHLIGHT_SOURCE, lineData(options.highlight()))
  }

  function renderHover() {
    overlay.add()
    overlay.setData(HOVER_SOURCE, hoverData())
  }

  function recolor() {
    overlay.paint('line-color', { [HIGHLIGHT_LAYER]: options.color() })
    overlay.paint('circle-stroke-color', { [HOVER_LAYER]: options.color() })
  }

  function renderAll() {
    renderHighlight()
    renderHover()
    renderProfile()
  }

  watch([options.geometry, options.gradient], renderProfile, { immediate: true })
  watch(options.highlight, renderHighlight, { immediate: true })
  watch(options.hoverPoint, renderHover, { immediate: true })
  watch(options.color, recolor)

  mapEventBus.on('style.load', renderAll)
  onUnmounted(() => {
    mapEventBus.off('style.load', renderAll)
    if (orderFrame !== null) cancelAnimationFrame(orderFrame)
    overlay.remove()
  })
}
