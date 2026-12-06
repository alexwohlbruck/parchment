/**
 * Where a canvas opens.
 *
 * The view its author saved, when there is one. Otherwise a frame around what
 * is on it, so a shared canvas never opens on wherever the reader last was.
 */

import { onScopeDispose, watch } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { canvasContentBounds, savedCamera } from '@/lib/canvas/canvas-view'
import { annotationBounds } from '@/lib/canvas/annotation-features'
import type {
  CanvasAnnotation,
  CanvasBody,
  CanvasCamera,
} from '@/types/canvas.types'

/** How close a canvas holding a single point is framed. */
const POINT_ZOOM = 15

export function useCanvasCamera() {
  const mapService = useMapService()
  const mapStore = useMapStore()

  /** The view on screen now, ready to be saved. */
  function current(): CanvasCamera | undefined {
    const map = mapStore.getMapStrategy()?.mapInstance
    if (!map) return undefined
    return savedCamera({
      center: map.getCenter(),
      zoom: map.getZoom(),
      bearing: map.getBearing(),
      pitch: map.getPitch(),
    })
  }

  function frame(body: CanvasBody) {
    if (body.camera) {
      mapService.flyTo(body.camera)
      return
    }
    const bounds = canvasContentBounds(body)
    if (bounds) frameBounds([bounds.minLng, bounds.minLat, bounds.maxLng, bounds.maxLat])
  }

  /** Fly to a box, or close in on it when it is a single point. */
  function frameBounds([minLng, minLat, maxLng, maxLat]: [number, number, number, number]) {
    if (minLng === maxLng && minLat === maxLat) {
      const zoom = mapStore.getMapStrategy()?.mapInstance?.getZoom?.() ?? 0
      mapService.flyTo({ center: [minLng, minLat], zoom: Math.max(POINT_ZOOM, zoom) })
      return
    }
    mapService.fitBounds({ minLng, minLat, maxLng, maxLat })
  }

  /** Fly to one mark. A canvas outgrows one screen quickly. */
  function frameAnnotation(annotation: CanvasAnnotation) {
    const bounds = annotationBounds(annotation)
    if (bounds) frameBounds(bounds)
  }

  /**
   * Frame a canvas being opened, once the map has settled. A cold load opens
   * the canvas while the map is still setting itself up, and a fit made then
   * is lost.
   */
  function open(body: CanvasBody) {
    let cancelled = false
    onScopeDispose(() => (cancelled = true))

    const settled = () => {
      const map = mapStore.getMapStrategy()?.mapInstance
      if (cancelled || !map) return
      if (map.loaded?.()) frame(body)
      else map.once?.('idle', () => !cancelled && frame(body))
    }

    if (mapService.isMapReady.value) {
      settled()
      return
    }
    const stop = watch(mapService.isMapReady, ready => {
      if (!ready) return
      stop()
      settled()
    })
  }

  return { current, open, frame, frameAnnotation, frameBounds }
}
