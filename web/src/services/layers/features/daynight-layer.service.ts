import type { Layer } from '@/types/map.types'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'
import { renderDayNightCanvas } from '@/lib/map-daynight/daynight-canvas'
import { DAYNIGHT_LAYER_ID, DAYNIGHT_SOURCE_ID, MERCATOR_LATITUDE_LIMIT, NIGHT_LIGHTS_ATTRIBUTION, dayNightOpacity } from '@/lib/map-daynight/daynight'
import { MapEngine, MapProjection } from '@/types/map.types'
import { isMapTimeLive, mapTime, onMapTimeChange } from '@/services/map/map-time.service'

const UPDATE_INTERVAL_MS = 60_000
const CANVAS_WIDTH = 720
const CANVAS_HEIGHT = 360
/** Coalesces a dragged time slider into one redraw per pause. */
const TIME_CHANGE_DEBOUNCE_MS = 80

const IMAGE_COORDINATES: [[number, number], [number, number], [number, number], [number, number]] = [
  [-180, MERCATOR_LATITUDE_LIMIT],
  [180, MERCATOR_LATITUDE_LIMIT],
  [180, -MERCATOR_LATITUDE_LIMIT],
  [-180, -MERCATOR_LATITUDE_LIMIT],
]

export function useDayNightLayerService() {
  let initialized = false
  let intervalId: ReturnType<typeof setInterval> | null = null
  let currentStrategy: MapStrategy | null = null
  let detach: (() => void) | null = null
  /** Whether the canvas missed an update while the layer was hidden. */
  let stale = false
  let pendingTimeChange: ReturnType<typeof setTimeout> | null = null
  /** The pinned instant the canvas shows; null while it follows the clock. */
  let drawnFor: number | null = null

  /** The canvas for the map's time, noting which pinned instant it shows. */
  function drawCanvas(): HTMLCanvasElement {
    const time = mapTime()
    drawnFor = isMapTimeLive() ? null : time.getTime()
    return renderDayNightCanvas(CANVAS_WIDTH, CANVAS_HEIGHT, time)
  }

  function isDayNightLayer(layer: Layer): boolean {
    return layer.configuration?.id === DAYNIGHT_LAYER_ID
  }

  function initializeDayNightLayer(mapStrategy: MapStrategy, layer: Layer) {
    if (initialized && currentStrategy === mapStrategy && mapStrategy.mapInstance.getLayer(DAYNIGHT_LAYER_ID)) return
    cleanup()
    currentStrategy = mapStrategy
    const map = mapStrategy.mapInstance

    const canvas = drawCanvas()
    const dataUrl = canvas.toDataURL('image/png')

    if (!map.getSource(DAYNIGHT_SOURCE_ID)) {
      map.addSource(DAYNIGHT_SOURCE_ID, {
        type: 'image',
        url: dataUrl,
        coordinates: IMAGE_COORDINATES,
      } as any)
    }

    if (!map.getLayer(DAYNIGHT_LAYER_ID)) {
      map.addLayer({
        id: DAYNIGHT_LAYER_ID,
        type: 'raster',
        source: DAYNIGHT_SOURCE_ID,
        paint: {
          'raster-opacity': dayNightOpacity(usesGlobeLighting()),
          'raster-fade-duration': 0,
        },
        layout: {
          visibility: layer.visible ? 'visible' : 'none',
        },
      } as any)
    }

    const source = map.getSource(DAYNIGHT_SOURCE_ID) as { attribution?: string } | undefined
    if (source && mapStrategy.options.engine === MapEngine.MAPLIBRE) {
      source.attribution = NIGHT_LIGHTS_ATTRIBUTION
      map.fire('sourcedata', { dataType: 'source', sourceDataType: 'metadata', sourceId: DAYNIGHT_SOURCE_ID })
    }
    const onProjection = () => {
      if (map.getLayer(DAYNIGHT_LAYER_ID)) {
        map.setPaintProperty(DAYNIGHT_LAYER_ID, 'raster-opacity', dayNightOpacity(usesGlobeLighting()))
      }
    }
    const maplibre = mapStrategy.options.engine === MapEngine.MAPLIBRE
    const onStyleData = () => {
      if (stale && map.getLayer(DAYNIGHT_LAYER_ID)) updateCanvas(map)
    }
    if (maplibre) map.on('projectiontransition', onProjection)
    map.on('styledata', onStyleData)
    map.on('remove', cleanup)
    const offTimeChange = onMapTimeChange(() => {
      if (pendingTimeChange) clearTimeout(pendingTimeChange)
      pendingTimeChange = setTimeout(() => {
        pendingTimeChange = null
        // A time that changed and changed back (a pinned time re-asserted
        // over a store's default, as the embed does at startup) is the
        // canvas already drawn: redrawing it would only cost a few frames.
        if (!isMapTimeLive() && mapTime().getTime() === drawnFor) return
        updateCanvas(map)
        map.triggerRepaint?.()
      }, TIME_CHANGE_DEBOUNCE_MS)
    })
    detach = () => {
      if (maplibre) map.off('projectiontransition', onProjection)
      map.off('styledata', onStyleData)
      map.off('remove', cleanup)
      offTimeChange()
    }
    intervalId = setInterval(() => {
      if (isMapTimeLive()) updateCanvas(map)
    }, UPDATE_INTERVAL_MS)
    initialized = true
  }

  function usesGlobeLighting() {
    return currentStrategy?.options.engine === MapEngine.MAPLIBRE
      && currentStrategy.options.projection === MapProjection.GLOBE
  }

  function updateCanvas(map: any) {
    const source = map.getSource(DAYNIGHT_SOURCE_ID)
    if (!source) return
    // Drawing and encoding the canvas holds the main thread for a few frames: not for a hidden layer, and not mid-gesture.
    if (map.getLayoutProperty(DAYNIGHT_LAYER_ID, 'visibility') === 'none') return void (stale = true)
    if (map.isMoving?.()) return void map.once('moveend', () => updateCanvas(map))
    stale = false
    const canvas = drawCanvas()
    source.updateImage({
      url: canvas.toDataURL('image/png'),
      coordinates: IMAGE_COORDINATES,
    })
  }

  function cleanup() {
    detach?.()
    detach = null
    if (pendingTimeChange) {
      clearTimeout(pendingTimeChange)
      pendingTimeChange = null
    }
    if (intervalId) {
      clearInterval(intervalId)
      intervalId = null
    }
    initialized = false
    currentStrategy = null
  }

  return {
    isDayNightLayer,
    initializeDayNightLayer,
    cleanup,
  }
}
