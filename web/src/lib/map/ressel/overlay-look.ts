import { MARKER_PLATE_SIZE } from '@/lib/map-marker/marker-metrics.mjs'
import type { ResselOverlayData, ResselOverlayLook, ResselValue } from '@/types/ressel.types'

export interface StyleLayer {
  id: string
  type: string
  source: string
  filter?: unknown
  minzoom?: number
  maxzoom?: number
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
      'circle-stroke-opacity': 'edgeOpacity',
      'circle-blur': 'blur',
    },
  },
}

/** `['interpolate', ['linear'], ['line-progress'], 0, a, 1, b]` as `[[0, a], [1, b]]`. */
function gradientStops(expression: unknown[]): [number, string][] {
  const stops = expression.slice(3)
  return Array.from({ length: stops.length / 2 }, (_, i) => [stops[i * 2] as number, stops[i * 2 + 1] as string])
}

const SIDES: Record<string, string> = {
  top: 'below',
  bottom: 'above',
  left: 'right',
  right: 'left',
  'top-left': 'below-right',
  'top-right': 'below-left',
  'bottom-left': 'above-right',
  'bottom-right': 'above-left',
}

/** Ressel reads a bare word as the name of a property. */
const worded = (value: ResselValue) => (typeof value === 'string' ? ['literal', value] : value)

const given = (part: Record<string, ResselValue | undefined>) =>
  Object.fromEntries(Object.entries(part).filter(([, value]) => value != null)) as Part

/** The icons and names of a symbol layer. */
function symbolLook(layout: Record<string, any>, paint: Record<string, any>): Pick<ResselOverlayLook, 'points' | 'text'> {
  const icon = layout['icon-image']
  const label = layout['text-field']
  const crowds = icon ? layout['icon-allow-overlap'] : layout['text-allow-overlap']
  const points = given({
    icon: icon && worded(icon),
    label: label && worded(label),
    rank: layout['symbol-sort-key'],
    whenCrowded: crowds ? 'show' : 'hide',
    size: layout['icon-size'],
    opacity: paint['icon-opacity'] ?? paint['text-opacity'],
    every: layout['symbol-placement'] === 'line' ? (layout['symbol-spacing'] ?? 250) : undefined,
  })
  if (label === undefined) return { points }
  const size = layout['text-size'] ?? 16
  const offset = layout['text-offset']
  // MapLibre measures from the point, Ressel from the edge of its icon.
  const away = typeof size === 'number' && typeof offset?.[1] === 'number' ? Math.hypot(...(offset as [number, number])) * size : undefined
  return {
    points,
    text: given({
      size,
      color: paint['text-color'],
      halo: paint['text-halo-color'],
      haloWidth: paint['text-halo-width'],
      maxWidth: layout['text-max-width'] ?? 10,
      lineHeight: layout['text-line-height'],
      side: SIDES[layout['text-anchor']],
      gap: away && Math.max(0, away - (icon ? MARKER_PLATE_SIZE / 2 : 0)),
    }),
  }
}

/** The test of a filter by one property's value or by kind of geometry, or null for any other filter. */
function filterTest(filter: unknown): ((feature: any) => boolean) | null {
  if (!filter) return () => true
  const [operator, subject, value] = filter as [string, unknown, unknown]
  if (!Array.isArray(subject)) return null
  if (operator === 'in' && subject[0] === 'geometry-type' && Array.isArray(value) && value[0] === 'literal') {
    return ({ geometry }) => value[1].includes(geometry.type)
  }
  if ((operator !== '==' && operator !== '!=') || subject[0] !== 'get') return null
  return ({ properties }) => (properties?.[subject[1]] === value) === (operator === '==')
}

/** A MapLibre line, fill, circle or symbol layer in Ressel's terms, or null for one of another kind. */
export function overlayLook({ type, filter, minzoom, maxzoom, layout, paint = {} }: StyleLayer, order: number): ResselOverlayLook | null {
  const shared = {
    order,
    ...(!filterTest(filter) && { only: filter as unknown[] }),
    ...((minzoom !== undefined || maxzoom !== undefined) && { zooms: [minzoom ?? 0, maxzoom ?? 24] as [number, number] }),
  }
  if (type === 'symbol') return { slot: 'label', ...shared, ...symbolLook(layout ?? {}, paint) }
  const kind = PARTS[type]
  if (!kind) return null
  const look: Part = {}
  for (const [property, value] of Object.entries(paint)) {
    if (kind.paint[property] && value != null) look[kind.paint[property]] = value
  }
  if (type === 'line') {
    // Ressel finds only what it draws, and unseen lines are there to be grabbed.
    if (look.opacity === 0) look.opacity = 0.001
    const gradient = (paint as Record<string, unknown>)['line-gradient']
    if (Array.isArray(gradient)) look.gradient = gradientStops(gradient)
    look.cap = (layout as Record<string, unknown> | undefined)?.['line-cap'] === 'round' ? 'round' : 'square'
  }
  // Lines and points stay in sight in front of buildings, as on MapLibre; areas lie on the ground.
  return { slot: type === 'fill' ? 'road' : 'label', ...shared, [kind.part]: look }
}

function outline(geometry: any) {
  if (geometry?.type === 'Polygon') return { type: 'MultiLineString', coordinates: geometry.coordinates }
  if (geometry?.type === 'MultiPolygon') return { type: 'MultiLineString', coordinates: geometry.coordinates.flat() }
  return geometry
}

/** Whether a shape has any place at all; Ressel refuses one without. */
const placed = ({ geometry }: any) => [geometry?.coordinates].flat(Infinity).some(Number.isFinite)

/** GeoJSON as a layer of this type sees it: a line layer draws the outlines of areas. */
export function overlayData({ type, filter }: Pick<StyleLayer, 'type' | 'filter'>, data: any): ResselOverlayData {
  // An involved filter is left to the engine.
  const passes = filterTest(filter) ?? (() => true)
  const features = data?.type === 'FeatureCollection' ? data.features : data?.type === 'Feature' ? [data] : []
  return {
    type: 'FeatureCollection',
    features: features.filter((feature: any) => placed(feature) && passes(feature)).map((feature: any, index: number) => ({
      ...feature,
      id: feature.id ?? index,
      geometry: type === 'line' ? outline(feature.geometry) : feature.geometry,
    })),
  }
}
