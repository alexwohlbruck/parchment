/**
 * Where a canvas opens: the view its author saved, or failing that, a frame
 * around everything on it.
 */

import * as turf from '@turf/turf'
import type { Feature } from 'geojson'
import { annotationFeature } from '@/lib/canvas/annotation-features'
import type { CanvasBody, CanvasCamera } from '@/types/canvas.types'

export interface CanvasBounds {
  minLng: number
  minLat: number
  maxLng: number
  maxLat: number
}

/**
 * The box around a canvas's visible marks and inline data, or null when it
 * holds nothing with a place of its own. Layers that live elsewhere — a
 * remote dataset, a collection, a route — come in as `extra`.
 */
export function canvasContentBounds(
  body: Pick<CanvasBody, 'annotations' | 'layers'>,
  extra: Feature[] = [],
): CanvasBounds | null {
  const features: Feature[] = [
    ...(body.annotations ?? [])
      .filter(annotation => annotation.visible !== false)
      .map(annotation => annotationFeature(annotation))
      .filter((feature): feature is Feature => feature !== null),
    ...body.layers.flatMap(layer =>
      layer.kind === 'data' && layer.visible && !layer.url
        ? layer.data.features.filter(feature => feature.geometry)
        : [],
    ),
    ...extra,
  ]
  if (!features.length) return null
  const [minLng, minLat, maxLng, maxLat] = turf.bbox({
    type: 'FeatureCollection',
    features,
  })
  if (![minLng, minLat, maxLng, maxLat].every(Number.isFinite)) return null
  return { minLng, minLat, maxLng, maxLat }
}

/** A camera worth saving: rounded, so a saved view doesn't carry float noise. */
export function savedCamera(camera: {
  center: { lng: number; lat: number } | [number, number]
  zoom: number
  bearing?: number
  pitch?: number
}): CanvasCamera {
  const [lng, lat] = Array.isArray(camera.center)
    ? camera.center
    : [camera.center.lng, camera.center.lat]
  const round = (value: number, places: number) =>
    Math.round(value * 10 ** places) / 10 ** places
  return {
    center: [round(lng, 6), round(lat, 6)],
    zoom: round(camera.zoom, 2),
    ...(camera.bearing ? { bearing: round(camera.bearing, 1) } : {}),
    ...(camera.pitch ? { pitch: round(camera.pitch, 1) } : {}),
  }
}
