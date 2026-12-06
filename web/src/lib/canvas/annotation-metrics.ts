import {
  circleAreaSquareMeters,
  circleCircumferenceMeters,
  pathLengthMeters,
  polygonAreaSquareMeters,
} from '@/lib/measure/measure'
import type { Position } from 'geojson'
import { type CanvasAnnotation } from '@/types/canvas.types'
import { annotationFeature } from '@/lib/canvas/annotation-features'

/**
 * Everything the measure tool could tell you about a mark.
 *
 * Measured with its helpers, so a line drawn on a canvas and a distance
 * measured on the map can never disagree about the same path. A shape has
 * more than one number worth knowing — an area is rarely interesting without
 * its perimeter — so this returns the set rather than picking one.
 */
export interface AnnotationMetric {
  /** Which unit formatter reads it. */
  kind: 'length' | 'area'
  /** Translation key under `canvases.annotations.metrics`. */
  key: 'length' | 'perimeter' | 'area' | 'radius' | 'circumference'
  value: number
}

export function annotationMetrics(
  annotation: CanvasAnnotation,
): AnnotationMetric[] {
  const points = (positions: Position[]) =>
    positions.map(([lng, lat]) => ({ lng, lat }))

  switch (annotation.tool) {
    case 'pin':
    case 'text':
    case 'note':
      return []

    case 'line':
    case 'doodle':
      return [
        {
          kind: 'length',
          key: 'length',
          value: pathLengthMeters(points(annotation.positions)),
        },
      ]

    case 'route':
      return [
        {
          kind: 'length',
          key: 'length',
          value: pathLengthMeters(
            points(annotation.routed?.geometry ?? annotation.positions),
          ),
        },
      ]

    case 'circle': {
      const radius = annotation.radiusMeters
      if (!radius) return []
      return [
        { kind: 'length', key: 'radius', value: radius },
        {
          kind: 'length',
          key: 'circumference',
          value: circleCircumferenceMeters(radius),
        },
        { kind: 'area', key: 'area', value: circleAreaSquareMeters(radius) },
      ]
    }

    case 'isochrone':
    case 'polygon':
    case 'rectangle': {
      const feature = annotationFeature(annotation)
      if (feature?.geometry.type !== 'Polygon') return []
      const ring = points(feature.geometry.coordinates[0])
      return [
        { kind: 'area', key: 'area', value: polygonAreaSquareMeters(ring) },
        { kind: 'length', key: 'perimeter', value: pathLengthMeters(ring) },
      ]
    }
  }
}

/** The one number worth putting in a list, where there is room for one. */
export function annotationMeasurement(
  annotation: CanvasAnnotation,
): AnnotationMetric | null {
  const metrics = annotationMetrics(annotation)
  return metrics.find(m => m.key === 'area') ?? metrics[0] ?? null
}
