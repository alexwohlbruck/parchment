/**
 * Colour ramps for styling data by value, and the palette for categories.
 *
 * Sequential and diverging ramps are ColorBrewer's 9-class schemes (viridis
 * excepted), sampled to whatever class count the layer asks for.
 */

export type RampKind = 'sequential' | 'diverging'

export interface ColorRamp {
  id: string
  kind: RampKind
  stops: string[]
}

export const COLOR_RAMPS: readonly ColorRamp[] = [
  { id: 'blues', kind: 'sequential', stops: ['#f7fbff', '#deebf7', '#c6dbef', '#9ecae1', '#6baed6', '#4292c6', '#2171b5', '#08519c', '#08306b'] },
  { id: 'orange-red', kind: 'sequential', stops: ['#fff7ec', '#fee8c8', '#fdd49e', '#fdbb84', '#fc8d59', '#ef6548', '#d7301f', '#b30000', '#7f0000'] },
  { id: 'greens', kind: 'sequential', stops: ['#f7fcf5', '#e5f5e0', '#c7e9c0', '#a1d99b', '#74c476', '#41ab5d', '#238b45', '#006d2c', '#00441b'] },
  { id: 'purples', kind: 'sequential', stops: ['#fcfbfd', '#efedf5', '#dadaeb', '#bcbddc', '#9e9ac8', '#807dba', '#6a51a3', '#54278f', '#3f007d'] },
  { id: 'yellow-blue', kind: 'sequential', stops: ['#ffffd9', '#edf8b1', '#c7e9b4', '#7fcdbb', '#41b6c4', '#1d91c0', '#225ea8', '#253494', '#081d58'] },
  { id: 'viridis', kind: 'sequential', stops: ['#fde725', '#b5de2b', '#6ece58', '#35b779', '#1f9e89', '#26828e', '#31688e', '#3e4989', '#482878', '#440154'] },
  { id: 'blue-red', kind: 'diverging', stops: ['#2166ac', '#4393c3', '#92c5de', '#d1e5f0', '#f7f7f7', '#fddbc7', '#f4a582', '#d6604d', '#b2182b'] },
  { id: 'purple-orange', kind: 'diverging', stops: ['#542788', '#8073ac', '#b2abd2', '#d8daeb', '#f7f7f7', '#fee0b6', '#fdb863', '#e08214', '#b35806'] },
  { id: 'teal-brown', kind: 'diverging', stops: ['#01665e', '#35978f', '#80cdc1', '#c7eae5', '#f5f5f5', '#f6e8c3', '#dfc27d', '#bf812d', '#8c510a'] },
]

export const DEFAULT_RAMP = 'blues'

/** Fixed order, so the same category keeps its colour as the list changes. */
export const CATEGORY_PALETTE = [
  '#2a78d6',
  '#eb6834',
  '#1baf7a',
  '#eda100',
  '#e87ba4',
  '#008300',
  '#6250d6',
  '#e34948',
]

export const DEFAULT_PALETTE = 'default'

/** Everything past the palette, and features with no value. */
export const OTHER_COLOR = '#a1a1aa'

export function findRamp(id: string | undefined): ColorRamp {
  return COLOR_RAMPS.find(ramp => ramp.id === id) ?? COLOR_RAMPS[0]
}

function parseHex(hex: string): [number, number, number] {
  const value = parseInt(hex.replace('#', ''), 16)
  return [(value >> 16) & 255, (value >> 8) & 255, value & 255]
}

function toHex(rgb: number[]): string {
  return `#${rgb.map(c => Math.round(c).toString(16).padStart(2, '0')).join('')}`
}

/** The colour at `t` (0–1) along a list of stops. */
export function colorAt(stops: string[], t: number): string {
  const position = Math.min(1, Math.max(0, t)) * (stops.length - 1)
  const index = Math.min(stops.length - 2, Math.floor(position))
  const local = position - index
  const from = parseHex(stops[index])
  const to = parseHex(stops[index + 1])
  return toHex(from.map((c, i) => c + (to[i] - c) * local))
}

/**
 * `count` colours from a ramp. A sequential ramp skips its palest end, which
 * would vanish into a light basemap.
 */
export function sampleRamp(ramp: ColorRamp, count: number): string[] {
  if (count <= 1) return [colorAt(ramp.stops, 1)]
  const start = ramp.kind === 'sequential' ? 0.15 : 0
  return Array.from({ length: count }, (_, i) =>
    colorAt(ramp.stops, start + ((1 - start) * i) / (count - 1)),
  )
}

/** A CSS gradient for previewing a ramp in a picker. */
export function rampGradient(ramp: ColorRamp): string {
  return `linear-gradient(to right, ${sampleRamp(ramp, 7).join(', ')})`
}

export interface HeatmapRamp {
  id: string
  stops: string[]
}

export const HEATMAP_RAMPS: readonly HeatmapRamp[] = [
  { id: 'default', stops: ['#3b82f6', '#10b981', '#facc15', '#f97316', '#ef4444'] },
  { id: 'viridis', stops: ['#3e4989', '#26828e', '#35b779', '#b5de2b', '#fde725'] },
  { id: 'magma', stops: ['#3b0f70', '#8c2981', '#de4968', '#fe9f6d', '#fcfdbf'] },
  { id: 'blues', stops: ['#9ecae1', '#6baed6', '#3182bd', '#08519c', '#08306b'] },
]

function withAlpha(hex: string, alpha: number): string {
  const [r, g, b] = parseHex(hex)
  return `rgba(${r},${g},${b},${alpha})`
}

/** `heatmap-color`, transparent at zero density so it doesn't wash the viewport. */
export function heatmapColorExpression(id: string | undefined): unknown[] {
  const ramp = HEATMAP_RAMPS.find(r => r.id === id) ?? HEATMAP_RAMPS[0]
  const expression: unknown[] = ['interpolate', ['linear'], ['heatmap-density'], 0, 'rgba(0,0,0,0)']
  ramp.stops.forEach((stop, i) => {
    const density = (i + 1) / ramp.stops.length
    expression.push(density, withAlpha(stop, Math.round((0.4 + 0.5 * density) * 100) / 100))
  })
  return expression
}

export function heatmapGradient(id: string): string {
  const ramp = HEATMAP_RAMPS.find(r => r.id === id) ?? HEATMAP_RAMPS[0]
  return `linear-gradient(to right, ${ramp.stops.join(', ')})`
}
