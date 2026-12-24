import type { ResselOverlayData, ResselOverlayLook, ResselValue } from '@/types/ressel.types'

export interface StyleLayer {
  id: string
  type: string
  source: string
  layout?: object
  paint?: object
}

type Part = Record<string, ResselValue>

const PARTS: Record<string, { part: 'lines' | 'areas' | 'circles'; paint: Record<string, string> }> = {
  line: {
    part: 'lines',
    paint: {
      'line-color': 'color',
      'line-width': 'width',
      'line-opacity': 'opacity',
      'line-blur': 'blur',
      'line-offset': 'offset',
      'line-dasharray': 'dash',
    },
  },
  fill: { part: 'areas', paint: { 'fill-color': 'color', 'fill-opacity': 'opacity' } },
  circle: {
    part: 'circles',
    paint: {
      'circle-radius': 'radius',
      'circle-color': 'color',
      'circle-opacity': 'opacity',
      'circle-stroke-color': 'edge',
      'circle-stroke-width': 'edgeWidth',
      'circle-blur': 'blur',
    },
  },
}

/** `['interpolate', ['linear'], ['line-progress'], 0, a, 1, b]` as `[[0, a], [1, b]]`. */
function gradientStops(expression: unknown[]): [number, string][] {
  const stops = expression.slice(3)
  return Array.from({ length: stops.length / 2 }, (_, i) => [stops[i * 2] as number, stops[i * 2 + 1] as string])
}

/** A MapLibre line, fill or circle layer in Ressel's terms, or null for a kind it cannot draw. */
export function overlayLook({ type, layout, paint = {} }: StyleLayer, order: number): ResselOverlayLook | null {
  const kind = PARTS[type]
  if (!kind) return null
  const look: Part = {}
  for (const [property, value] of Object.entries(paint)) {
    if (kind.paint[property] && value != null) look[kind.paint[property]] = value
  }
  if (type === 'line') {
    const gradient = (paint as Record<string, unknown>)['line-gradient']
    if (Array.isArray(gradient)) look.gradient = gradientStops(gradient)
    look.cap = (layout as Record<string, unknown> | undefined)?.['line-cap'] === 'round' ? 'round' : 'square'
  }
  // Lines and points stay in sight in front of buildings, as on MapLibre; areas lie on the ground.
  return { slot: type === 'fill' ? 'road' : 'label', order, [kind.part]: look }
}

function outline(geometry: any) {
  if (geometry?.type === 'Polygon') return { type: 'MultiLineString', coordinates: geometry.coordinates }
  if (geometry?.type === 'MultiPolygon') return { type: 'MultiLineString', coordinates: geometry.coordinates.flat() }
  return geometry
}

/** Whether a shape has any place at all; Ressel refuses one without. */
const placed = ({ geometry }: any) => [geometry?.coordinates].flat(Infinity).some(Number.isFinite)

/** GeoJSON as a layer of this type sees it: a line layer draws the outlines of areas. */
export function overlayData(type: string, data: any): ResselOverlayData {
  const features = data?.type === 'FeatureCollection' ? data.features : data?.type === 'Feature' ? [data] : []
  return {
    type: 'FeatureCollection',
    features: features.filter(placed).map((feature: any, index: number) => ({
      ...feature,
      id: feature.id ?? index,
      geometry: type === 'line' ? outline(feature.geometry) : feature.geometry,
    })),
  }
}
