/** Which paint properties make a layer see-through, by layer type. */
const OPACITY: Record<string, string[]> = {
  fill: ['fill-opacity'],
  line: ['line-opacity'],
  circle: ['circle-opacity', 'circle-stroke-opacity'],
  symbol: ['icon-opacity', 'text-opacity'],
  'fill-extrusion': ['fill-extrusion-opacity'],
  raster: ['raster-opacity'],
  heatmap: ['heatmap-opacity'],
}

/** A layer's opacity paint scaled to `factor`, by property, for each one it has. */
export function fadedPaint(type: string, current: (property: string) => unknown, factor: number): Record<string, unknown> {
  const out: Record<string, unknown> = {}
  for (const property of OPACITY[type] ?? []) out[property] = scaleOpacity(current(property), factor)
  return out
}

const isZoom = (e: unknown) => Array.isArray(e) && e[0] === 'zoom'

/**
 * An opacity value times `factor`. A zoom curve has to stay the outermost
 * expression, so its outputs are scaled rather than the whole of it.
 */
export function scaleOpacity(value: unknown, factor: number): unknown {
  if (value === undefined || value === null) return factor
  if (typeof value === 'number') return value * factor
  if (Array.isArray(value)) {
    if (value[0] === 'interpolate' && isZoom(value[2]))
      return value.map((v, i) => (i >= 4 && i % 2 === 0 ? scaleOpacity(v, factor) : v))
    if (value[0] === 'step' && isZoom(value[1]))
      return value.map((v, i) => (i >= 2 && i % 2 === 0 ? scaleOpacity(v, factor) : v))
    return ['*', value, factor]
  }
  if (typeof value === 'object' && Array.isArray((value as any).stops))
    return { ...(value as any), stops: (value as any).stops.map(([z, v]: [unknown, unknown]) => [z, scaleOpacity(v, factor)]) }
  return value
}

/** How solid the 3D buildings, and the rest of the surface, stay while a floor plan shows a basement under them. */
export const BASEMENT_BUILDING_OPACITY = 0
export const BASEMENT_SURFACE_OPACITY = 0.22

const BASEMENT_FADE_MS = 300

/** The surface's opacity alongside the buildings', on the same ease. */
export function surfaceOpacityFor(buildingOpacity: number): number {
  const t = (1 - buildingOpacity) / (1 - BASEMENT_BUILDING_OPACITY)
  return 1 - t * (1 - BASEMENT_SURFACE_OPACITY)
}

/** Where an ease-out fade from `from` to `target` has got to, and whether it has finished. */
export function fadeAt(from: number, target: number, elapsedMs: number): { opacity: number; done: boolean } {
  const t = Math.min(1, elapsedMs / BASEMENT_FADE_MS)
  return { opacity: from + (target - from) * t * (2 - t), done: t >= 1 }
}
