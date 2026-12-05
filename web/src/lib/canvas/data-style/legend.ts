/**
 * What a data layer's legend says: one swatch for a single colour, one per
 * category, or one per class with its range.
 */
import type { CanvasBody, CanvasDataLayer } from '@/types/canvas.types'
import { canvasStack, stackDrawOrder } from '@/lib/canvas/canvas-stack'
import { HEATMAP_RAMPS } from './color-ramps'

export interface LegendItem {
  color: string
  label: string
}

export type DataLegend =
  | { kind: 'simple'; color: string }
  | { kind: 'category'; property: string; items: LegendItem[]; other: string | null }
  | { kind: 'value'; property: string; items: LegendItem[] }
  | { kind: 'heatmap'; stops: string[] }

/** Three significant figures, compacted: 1,234,567 → 1.23M. */
export function formatClassValue(value: number, locale?: string): string {
  const magnitude = Math.abs(value)
  return new Intl.NumberFormat(locale, {
    notation: magnitude >= 10_000 ? 'compact' : 'standard',
    maximumSignificantDigits: magnitude >= 10_000 || magnitude < 1 ? 3 : undefined,
    maximumFractionDigits: magnitude >= 1 ? 1 : undefined,
  }).format(value)
}

export function classLabels(breaks: number[], locale?: string): string[] {
  return breaks.slice(0, -1).map((low, i) => {
    const high = breaks[i + 1]
    const from = formatClassValue(low, locale)
    return low === high ? from : `${from} – ${formatClassValue(high, locale)}`
  })
}

export function dataLegend(
  layer: CanvasDataLayer,
  defaultColor: string,
  resolve: (color: string) => string = c => c,
  locale?: string,
): DataLegend {
  const style = layer.style ?? {}
  if (layer.render === 'heatmap') {
    const ramp = HEATMAP_RAMPS.find(r => r.id === style.heatmapRamp) ?? HEATMAP_RAMPS[0]
    return { kind: 'heatmap', stops: ramp.stops }
  }
  const colorBy = style.colorBy
  if (colorBy?.kind === 'category') {
    return {
      kind: 'category',
      property: colorBy.property,
      items: colorBy.categories.map(c => ({ color: resolve(c.color), label: c.value })),
      other: colorBy.hasOther ? resolve(colorBy.otherColor) : null,
    }
  }
  if (colorBy?.kind === 'value') {
    const labels = classLabels(colorBy.breaks, locale)
    return {
      kind: 'value',
      property: colorBy.property,
      items: colorBy.colors.map((color, i) => ({
        color: resolve(color),
        label: labels[i] ?? '',
      })),
    }
  }
  return { kind: 'simple', color: resolve(style.color ?? defaultColor) }
}

/** Data layers actually on the map, topmost first, as a legend lists them. */
export function visibleDataLayers(body: CanvasBody): CanvasDataLayer[] {
  return stackDrawOrder(canvasStack(body))
    .flatMap(({ item, visible }) =>
      visible && item.kind === 'layer' && item.layer.kind === 'data'
        ? [item.layer]
        : [],
    )
    .reverse()
}
