import type { LayerSpecification, StyleSpecification } from 'maplibre-gl'
import type { FlavorId } from './tokens'
import { hslToHex, parseColorToHsl } from '@/lib/color/color-tint'
import { BUILDINGS_SOURCE, FURNITURE_SOURCE, LANDMARK_SOURCE } from './detail-layers'
import { GLOBE_RELIEF_SOURCE, GLOBE_SOURCE } from './globe-layers'
import { INDOOR_SOURCE } from './indoor-layers'
import { ROADS_ONLY_BACKGROUND, roadsOnlyLayers } from './roads-only'
import { SOURCE } from './build'

/** The raster map the watches draw (spec 31i): the charlotte look, glyph POIs, standard roads. */
export const WATCH_VARIANTS = [
  { key: 'watch-light', flavor: 'light' },
  { key: 'watch-dark', flavor: 'dark' },
] as const satisfies readonly { key: string; flavor: FlavorId }[]

export const WATCH_BASE = { mapStyle: 'charlotte', poiStyle: 'glyph', hdRoads: false } as const

/** One size step up for labels and icons, read at arm's length. */
export const WATCH_LABEL_SCALE = 1.15
export const WATCH_ROAD_SCALE = 1.15

const DROPPED_SOURCES = new Set([GLOBE_SOURCE, GLOBE_RELIEF_SOURCE, LANDMARK_SOURCE, FURNITURE_SOURCE, INDOOR_SOURCE, BUILDINGS_SOURCE])
const DEFAULT_TEXT_SIZE = 16
const DEFAULT_ICON_SIZE = 1
const DEFAULT_LINE_WIDTH = 1

type Value = unknown

const isZoom = (input: Value) => Array.isArray(input) && input[0] === 'zoom'

/** `value` times `k`, keeping a zoom curve at the top level where the style spec requires it. */
export function scaleValue(value: Value, k: number): Value {
  if (typeof value === 'number') return value * k
  if (Array.isArray(value)) {
    const [op] = value
    if ((op === 'interpolate' || op === 'interpolate-hcl' || op === 'interpolate-lab') && isZoom(value[2])) {
      return [...value.slice(0, 3), ...value.slice(3).map((v, i) => (i % 2 ? scaleValue(v, k) : v))]
    }
    if (op === 'step' && isZoom(value[1])) {
      return [op, value[1], scaleValue(value[2], k), ...value.slice(3).map((v, i) => (i % 2 ? scaleValue(v, k) : v))]
    }
    return ['*', value, k]
  }
  if (value && typeof value === 'object' && 'stops' in value) {
    const fn = value as { stops: [Value, Value][] }
    return { ...fn, stops: fn.stops.map(([input, output]) => [input, scaleValue(output, k)]) }
  }
  return value
}

function scaled(props: Record<string, Value> | undefined, key: string, fallback: number, k: number) {
  return { ...props, [key]: scaleValue(props?.[key] ?? fallback, k) }
}

function watchLayer(layer: LayerSpecification): LayerSpecification {
  const l = layer as LayerSpecification & { layout?: Record<string, Value>; paint?: Record<string, Value>; 'source-layer'?: string }
  if (l.type === 'symbol') {
    const layout = scaled(scaled(l.layout, 'text-size', DEFAULT_TEXT_SIZE, WATCH_LABEL_SCALE), 'icon-size', DEFAULT_ICON_SIZE, WATCH_LABEL_SCALE)
    // A label whose anchor is in the next tile isn't in this tile's data, so one crossing the edge would be cut.
    return { ...l, layout: { ...layout, 'symbol-avoid-edges': true } } as LayerSpecification
  }
  if (l.type === 'line' && l['source-layer'] === 'transportation') {
    return { ...l, paint: scaled(l.paint, 'line-width', DEFAULT_LINE_WIDTH, WATCH_ROAD_SCALE) } as LayerSpecification
  }
  return layer
}

/** A flat copy of a basemap style for raster tiles: no terrain, sky, globe, 3D, landmarks, furniture or indoor. */
export function watchStyle(style: StyleSpecification, name: string): StyleSpecification {
  const { sky: _sky, terrain: _terrain, projection: _projection, ...rest } = style as StyleSpecification & Record<string, unknown>
  const sources = Object.fromEntries(Object.entries(style.sources).filter(([id]) => !DROPPED_SOURCES.has(id)))
  const layers = style.layers
    .filter(l => l.type !== 'fill-extrusion' && l.type !== 'hillshade' && !('source' in l && DROPPED_SOURCES.has(l.source as string)))
    .map(watchLayer)
  return { ...rest, name, sources, layers } as StyleSpecification
}

/** The vector map Wear OS draws (spec 31i): the Extreme saver's grey roads on black, at the watch's label and road sizes. */
export const WATCH_MONO = 'watch-mono'

/**
 * [flat], a dark {@link watchStyle}, as the Extreme battery saver draws it: roads and their labels only. Labels draw
 * no icons, so the watch never fetches the sprite.
 */
export function watchMonoStyle(flat: StyleSpecification, name: string): StyleSpecification {
  const { sprite: _sprite, ...rest } = flat
  const layers = roadsOnlyLayers(flat.layers).map(withoutIcon)
  return { ...rest, name, sources: { [SOURCE]: flat.sources[SOURCE] }, layers: [ROADS_ONLY_BACKGROUND, ...layers] }
}

function withoutIcon(layer: LayerSpecification): LayerSpecification {
  if (layer.type !== 'symbol' || !layer.layout) return layer
  const layout = Object.fromEntries(Object.entries(layer.layout).filter(([key]) => !key.startsWith('icon-')))
  const paint = layer.paint && Object.fromEntries(Object.entries(layer.paint).filter(([key]) => !key.startsWith('icon-')))
  return { ...layer, layout, ...(paint ? { paint } : {}) } as LayerSpecification
}

/** The hex the watch fills a tile with before it loads: the style's background at street zoom. */
export function watchBackground(style: StyleSpecification): string | null {
  const background = style.layers.find(l => l.type === 'background') as { paint?: { 'background-color'?: unknown } } | undefined
  const color = background?.paint?.['background-color']
  const value = typeof color === 'string' ? color : (color as { stops?: [number, unknown][] } | undefined)?.stops?.at(-1)?.[1]
  const hsl = typeof value === 'string' ? parseColorToHsl(value) : null
  return hsl && hslToHex(hsl.h, hsl.s, hsl.l)
}
