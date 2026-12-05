/**
 * Turning a data layer into the style layers that draw it.
 *
 * The canvas UI offers four ways to render a set of features — points, lines,
 * shapes, a heatmap — rather than the nine layer types the style spec has,
 * because that is the choice people actually make about their own data. Each
 * one expands here into the layers the engine needs, which is sometimes more
 * than one: shapes want a fill and an outline, points want a dot and
 * (optionally) a label above it.
 *
 * A `filter` on each layer keeps a mixed document honest — a KML with both
 * tracks and waypoints drawn as "shapes" should show its polygons rather than
 * nothing, and the point layers shouldn't try to draw a LineString.
 */

import type { CanvasDataRender, CanvasDataStyle } from '@/types/canvas.types'
import { heatmapColorExpression } from './data-style/color-ramps'
import {
  colorExpression,
  combineFilters,
  filterExpression,
  radiusExpression,
} from './data-style/style-expressions'

/** One style layer, with its source already resolved to an id. */
export interface PresetLayer {
  /** Suffix appended to the canvas layer's id, so ids stay stable. */
  suffix: string
  configuration: Record<string, unknown>
}

export const DATA_RENDERS: readonly CanvasDataRender[] = [
  'points',
  'lines',
  'shapes',
  'heatmap',
]

const DEFAULTS: Record<CanvasDataRender, { color: string; size: number; opacity: number }> = {
  points: { color: '#2563eb', size: 6, opacity: 0.9 },
  lines: { color: '#2563eb', size: 3, opacity: 0.9 },
  shapes: { color: '#2563eb', size: 2, opacity: 0.35 },
  heatmap: { color: '#2563eb', size: 30, opacity: 0.8 },
}

export function defaultStyleFor(render: CanvasDataRender): CanvasDataStyle {
  return { ...DEFAULTS[render] }
}

/** Geometry filters, so one document can be drawn several ways. */
const POINTS_ONLY = ['match', ['geometry-type'], ['Point', 'MultiPoint'], true, false]
const LINES_ONLY = [
  'match',
  ['geometry-type'],
  ['LineString', 'MultiLineString'],
  true,
  false,
]
const POLYGONS_ONLY = [
  'match',
  ['geometry-type'],
  ['Polygon', 'MultiPolygon'],
  true,
  false,
]
const UNCLUSTERED = ['!', ['has', 'point_count']]
const CLUSTERS = ['has', 'point_count']

const LABEL_PAINT = {
  'text-color': '#111827',
  'text-halo-color': '#ffffff',
  'text-halo-width': 1.2,
}

/** Clustering only means something for dots. */
function clusters(render: CanvasDataRender, style: CanvasDataStyle | undefined) {
  return render === 'points' && !!style?.cluster
}

/**
 * Options the layer's GeoJSON source needs beyond its data. A clustered
 * source takes the filter itself, so the counts only include what is shown.
 */
export function presetSource(
  render: CanvasDataRender,
  style: CanvasDataStyle | undefined,
): Record<string, unknown> {
  if (!clusters(render, style)) return {}
  const filter = filterExpression(style?.filter)
  return {
    cluster: true,
    clusterRadius: 50,
    clusterMaxZoom: 14,
    ...(filter ? { filter } : {}),
  }
}

export function presetLayers(
  render: CanvasDataRender,
  sourceId: string,
  style: CanvasDataStyle | undefined,
  resolveColor: (color: string) => string = c => c,
): PresetLayer[] {
  const resolved = { ...DEFAULTS[render], ...style }
  const color = resolveColor(resolved.color)
  const size = resolved.size
  const opacity = resolved.opacity
  const fill = style?.colorBy ? colorExpression(style.colorBy, resolveColor) : color
  const clustered = clusters(render, style)
  const userFilter = clustered ? null : filterExpression(style?.filter)
  const zoomRange = {
    ...(style?.minZoom != null ? { minzoom: style.minZoom } : {}),
    ...(style?.maxZoom != null ? { maxzoom: style.maxZoom } : {}),
  }
  const layer = (
    suffix: string,
    geometry: unknown[],
    configuration: Record<string, unknown>,
  ): PresetLayer => ({
    suffix,
    configuration: {
      ...configuration,
      source: sourceId,
      filter: combineFilters(geometry, userFilter),
      ...zoomRange,
    },
  })

  if (render === 'points') {
    const radius = style?.sizeBy ? radiusExpression(style.sizeBy) : size
    const dots = clustered ? ['all', POINTS_ONLY, UNCLUSTERED] : POINTS_ONLY
    const layers: PresetLayer[] = []
    if (clustered) {
      layers.push(
        layer('-clusters', CLUSTERS, {
          type: 'circle',
          paint: {
            'circle-color': color,
            'circle-radius': ['step', ['get', 'point_count'], 14, 10, 18, 50, 24],
            'circle-opacity': opacity,
            'circle-stroke-width': 2,
            'circle-stroke-color': '#ffffff',
          },
        }),
        layer('-cluster-count', CLUSTERS, {
          type: 'symbol',
          layout: {
            'text-field': ['get', 'point_count_abbreviated'],
            'text-size': 11,
            'text-allow-overlap': true,
          },
          paint: { 'text-color': '#ffffff' },
        }),
      )
    }
    layers.push(
      layer('-points', dots, {
        type: 'circle',
        paint: {
          'circle-color': fill,
          'circle-radius': radius,
          'circle-opacity': opacity,
          'circle-stroke-width': 1.5,
          'circle-stroke-color': '#ffffff',
          'circle-stroke-opacity': Math.min(1, opacity + 0.1),
        },
      }),
    )

    if (style?.labelProperty) {
      // Clear the dot, whatever radius it was given.
      const offset = style.sizeBy
        ? {
            'text-variable-anchor': ['top'],
            'text-radial-offset': ['+', ['/', radius, 12], 0.6],
          }
        : { 'text-anchor': 'top', 'text-offset': [0, size / 12 + 0.6] }
      layers.push(
        layer('-labels', dots, {
          type: 'symbol',
          layout: {
            'text-field': ['coalesce', ['get', style.labelProperty], ''],
            'text-size': 12,
            ...offset,
            'text-allow-overlap': false,
            'text-optional': true,
          },
          paint: LABEL_PAINT,
        }),
      )
    }
    return layers
  }

  if (render === 'lines') {
    const layers = [
      layer('-lines', LINES_ONLY, {
        type: 'line',
        layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: {
          'line-color': fill,
          'line-width': size,
          'line-opacity': opacity,
        },
      }),
    ]
    if (style?.labelProperty) {
      layers.push(
        layer('-labels', LINES_ONLY, {
          type: 'symbol',
          layout: {
            'symbol-placement': 'line',
            'text-field': ['coalesce', ['get', style.labelProperty], ''],
            'text-size': 12,
            'text-offset': [0, -(size / 24 + 0.6)],
            'symbol-spacing': 300,
          },
          paint: LABEL_PAINT,
        }),
      )
    }
    return layers
  }

  if (render === 'shapes') {
    const layers = [
      layer('-fill', POLYGONS_ONLY, {
        type: 'fill',
        paint: { 'fill-color': fill, 'fill-opacity': opacity },
      }),
      layer('-outline', POLYGONS_ONLY, {
        type: 'line',
        layout: { 'line-join': 'round' },
        // Graduated fills are told apart by their own colour; the borders
        // between them only need to separate.
        paint: style?.colorBy
          ? { 'line-color': '#ffffff', 'line-width': size, 'line-opacity': 0.8 }
          : { 'line-color': color, 'line-width': size, 'line-opacity': 1 },
      }),
    ]
    if (style?.labelProperty) {
      layers.push(
        layer('-labels', POLYGONS_ONLY, {
          type: 'symbol',
          layout: {
            'text-field': ['coalesce', ['get', style.labelProperty], ''],
            'text-size': 12,
            'text-max-width': 8,
            'text-allow-overlap': false,
          },
          paint: LABEL_PAINT,
        }),
      )
    }
    return layers
  }

  return [
    layer('-heatmap', POINTS_ONLY, {
      type: 'heatmap',
      paint: {
        'heatmap-radius': size,
        'heatmap-opacity': opacity,
        'heatmap-color': heatmapColorExpression(style?.heatmapRamp),
      },
    }),
  ]
}

/**
 * The render mode that suits a document, used when data first arrives.
 * Mirrors `inferLayerKind` but speaks the canvas's four modes.
 */
export function inferRender(
  geometryCounts: Record<string, number>,
): CanvasDataRender {
  const points = (geometryCounts.Point ?? 0) + (geometryCounts.MultiPoint ?? 0)
  const lines =
    (geometryCounts.LineString ?? 0) + (geometryCounts.MultiLineString ?? 0)
  const polygons =
    (geometryCounts.Polygon ?? 0) + (geometryCounts.MultiPolygon ?? 0)

  if (polygons >= points && polygons >= lines && polygons > 0) return 'shapes'
  if (lines >= points && lines > 0) return 'lines'
  return 'points'
}

/** Count geometry types in a collection, for `inferRender`. */
export function countGeometries(collection: {
  features?: { geometry?: { type?: string } | null }[]
}): Record<string, number> {
  const counts: Record<string, number> = {}
  for (const feature of collection.features ?? []) {
    const type = feature?.geometry?.type
    if (type) counts[type] = (counts[type] ?? 0) + 1
  }
  return counts
}
