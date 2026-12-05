/**
 * Annotations — the things you draw straight onto a canvas.
 *
 * Deliberately not layers. Dropping a pin or ringing an area is the fastest
 * thing anyone does on a map, and making that create a layer first put filing
 * between the user and the mark. Layers are for data that came from somewhere;
 * annotations are for marks you made.
 *
 * Each one stores the positions that were clicked, not the geometry those
 * positions imply. A rectangle stays two corners and a circle stays a centre
 * and a radius, so they remain what they are — and the document stays small,
 * which matters because it is saved whole.
 */

import * as turf from '@turf/turf'
import type { Feature, FeatureCollection, Position } from 'geojson'
import { markerImageId } from '@/lib/map-marker'
import {
  type AnnotationTool,
  type CanvasAnnotation,
} from '@/types/canvas.types'
import {
  DEFAULT_ANNOTATION_COLOR,
  DEFAULT_LABEL_POSITION,
  annotationStyle,
  annotationGlyph,
  annotationMarkerSpec,
} from '@/lib/canvas/annotation-style'
import { CIRCLE_STEPS, rectangleRing } from '@/lib/canvas/annotation-geometry'
import { TOOL_MINIMUM } from '@/lib/canvas/annotation-tools'
import { annotationTextPaint, textPlateId } from '@/lib/canvas/annotation-text'

/**
 * The GeoJSON an annotation draws as, or null when it doesn't yet have enough
 * positions — which is the normal state mid-draw.
 */
export function annotationFeature(
  annotation: CanvasAnnotation,
  /**
   * Turns a colour name into something the map can paint. Left alone by
   * default so the geometry here stays testable without a document.
   */
  resolveColor: (color: string) => string = color => color,
  /** Which flavor the marker is tinted for; see `map-marker/marker-paint`. */
  isDark = false,
): Feature | null {
  const { tool, positions } = annotation
  // A committed circle keeps its centre and a radius, so it needs one
  // position where drawing one needs two.
  const needed =
    tool === 'isochrone'
      ? 1
      : tool === 'circle' && annotation.radiusMeters
        ? 1
        : // Two opposite corners still draw: that is what rectangles made
          // before they could be angled hold.
          tool === 'rectangle'
          ? 2
          : TOOL_MINIMUM[tool]
  if (positions.length < needed) return null

  const properties = {
    id: annotation.id,
    tool,
    color: resolveColor(annotation.color ?? DEFAULT_ANNOTATION_COLOR),
    labelPosition: annotation.labelPosition ?? DEFAULT_LABEL_POSITION,
    // An empty label draws nothing, which is also how the label toggle is
    // expressed to the style layer.
    label: annotation.labelVisible === false ? '' : (annotation.label ?? ''),
    icon: annotationGlyph(annotation),
    // The saved-place marker layers read these names; a pin on a canvas is
    // the same kind of thing as a pin in your library, so it draws the same.
    iconPack: 'lucide',
    iconColor: resolveColor(annotation.color ?? DEFAULT_ANNOTATION_COLOR),
    // Empty for a disc, whose plate is a circle layer rather than an image.
    // The shape layers filter on `markerShape`, so a pin only ever reaches the
    // layer that knows how to draw it.
    markerImage: (() => {
      const spec = annotationMarkerSpec(annotation, resolveColor, isDark)
      return spec ? markerImageId(spec) : ''
    })(),
    // Everything the paint expressions read. Resolved here rather than in the
    // layers so one place decides what a mark looks like unstyled.
    ...annotationStyle(annotation, resolveColor),
  }

  switch (tool) {
    case 'text':
    case 'note': {
      const paint = annotationTextPaint(annotation, resolveColor, isDark)
      return {
        type: 'Feature',
        geometry: { type: 'Point', coordinates: positions[0] },
        properties: {
          ...properties,
          // The words are the mark, so they draw whatever the label toggle says.
          label: annotation.label ?? '',
          textColor: paint.textColor,
          haloColor: paint.haloColor,
          haloWidth: paint.haloWidth,
          plateImage: paint.plate ? textPlateId(paint.plate) : '',
        },
      }
    }
    case 'pin':
      return {
        type: 'Feature',
        geometry: { type: 'Point', coordinates: positions[0] },
        properties,
      }
    case 'line':
    case 'doodle':
      return {
        type: 'Feature',
        geometry: { type: 'LineString', coordinates: positions },
        properties,
      }
    case 'route':
      return {
        type: 'Feature',
        geometry: {
          type: 'LineString',
          // Fall back to the straight line between waypoints while the engine
          // is still thinking, so the shape never disappears mid-draw.
          coordinates: annotation.routed?.geometry ?? positions,
        },
        properties: { ...properties, routed: !!annotation.routed },
      }
    case 'polygon':
      return {
        type: 'Feature',
        geometry: {
          // Rings must close on themselves; the user shouldn't have to click
          // the first vertex again to say so.
          type: 'Polygon',
          coordinates: [[...positions, positions[0]]],
        },
        properties,
      }
    case 'rectangle':
      return {
        type: 'Feature',
        geometry: {
          type: 'Polygon',
          coordinates: [rectangleRing(positions)],
        },
        properties,
      }
    case 'isochrone': {
      const rings = annotation.isochrone?.geometry
      if (!rings?.length) return null
      return {
        type: 'Feature',
        geometry: { type: 'Polygon', coordinates: rings },
        properties: {
          ...properties,
          minutes: annotation.isochrone!.minutes,
          mode: annotation.isochrone!.mode,
        },
      }
    }

    case 'circle': {
      const radius =
        annotation.radiusMeters ??
        turf.distance(positions[0], positions[1], { units: 'meters' })
      if (!radius) return null
      const circle = turf.circle(positions[0], radius, {
        steps: CIRCLE_STEPS,
        units: 'meters',
      })
      return { ...circle, properties } as Feature
    }
  }
}

/**
 * The rubber band from the last placed vertex to the cursor.
 *
 * Drawing without one is guesswork: you click, and nothing happens until the
 * next click. For a polygon it also shows the edge that will close the ring,
 * so the shape you are making is the shape you can see.
 */
export function guideFeature(
  tool: AnnotationTool,
  positions: Position[],
  cursor: Position | null,
): Feature | null {
  if (!cursor || !positions.length) return null
  // A doodle is already under the pointer, and an isochrone has nothing to
  // reach towards — a band to either is just a line across the map.
  if (tool === 'pin' || tool === 'circle') return null
  if (tool === 'doodle' || tool === 'isochrone') return null
  // A rectangle's first click only sets a baseline; there is no shape to
  // preview until the second, so show the line being laid down.
  if (tool === 'rectangle') {
    return positions.length === 1
      ? {
          type: 'Feature',
          geometry: { type: 'LineString', coordinates: [positions[0], cursor] },
          properties: { guide: true },
        }
      : null
  }

  const last = positions[positions.length - 1]
  const coordinates =
    // A polygon shows both open edges, so the ring reads as a ring.
    tool === 'polygon' && positions.length >= 2
      ? [last, cursor, positions[0]]
      : [last, cursor]

  return {
    type: 'Feature',
    geometry: { type: 'LineString', coordinates },
    properties: { guide: true },
  }
}

/**
 * Everything drawn on a canvas, as one collection for one map source.
 * `extra` carries the in-progress annotation and its rubber band.
 */
export function annotationsCollection(
  annotations: CanvasAnnotation[] | undefined,
  /**
   * Which mark is selected, carried on the feature rather than matched by a
   * layer filter. A filter lives in the layer's configuration, so changing it
   * means taking the layer off the map and putting it back; a property rides
   * along with the data the source is already being given.
   */
  selectedId: string | null = null,
  resolveColor: (color: string) => string = color => color,
  isDark = false,
): FeatureCollection {
  return {
    type: 'FeatureCollection',
    features: (annotations ?? [])
      .filter(annotation => annotation.visible !== false)
      .map(annotation => {
        const feature = annotationFeature(annotation, resolveColor, isDark)
        if (feature && annotation.id === selectedId) {
          feature.properties = { ...feature.properties, selected: true }
        }
        return feature
      })
      .filter((feature): feature is Feature => feature !== null),
  }
}

/** The box a mark covers, as `[minLng, minLat, maxLng, maxLat]`. */
export function annotationBounds(
  annotation: CanvasAnnotation,
): [number, number, number, number] | null {
  const feature = annotationFeature(annotation)
  if (!feature) return null
  const [minLng, minLat, maxLng, maxLat] = turf.bbox(feature as never)
  return [minLng, minLat, maxLng, maxLat]
}
