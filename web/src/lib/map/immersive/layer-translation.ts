import { cssColorToHex } from '@/lib/color/color-convert'

export type Rgba = readonly [number, number, number, number]

const TRANSPARENT: Rgba = [0, 0, 0, 0]
const FALLBACK: Rgba = [0.45, 0.45, 0.5, 1]

/** The styles an ImmersiveMap layer draws its source's polygons, lines and points with. */
export interface TranslatedLayer {
  polygonStyle: { fillColor: Rgba; strokeColor: Rgba; strokeWidthPoints: number }
  polylineStyle: { color: Rgba; widthPoints: number }
  pointStyle: { color: Rgba; radiusPoints: number; strokeColor: Rgba; strokeWidthPoints: number }
  zoomRange?: readonly [number, number]
}

function hexToRgba(hex: string): Rgba | null {
  const digits = hex.replace('#', '')
  const full = digits.length <= 4 ? [...digits].map(d => d + d).join('') : digits
  if (!/^[0-9a-f]{6}([0-9a-f]{2})?$/i.test(full)) return null
  const channel = (i: number) => parseInt(full.slice(i, i + 2), 16) / 255
  return [channel(0), channel(2), channel(4), full.length === 8 ? channel(6) : 1]
}

export function cssColorToRgba(value: string): Rgba | null {
  const rgb = value.match(/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:[,\s/]+([\d.]+%?))?\s*\)$/i)
  if (rgb) {
    const alpha = rgb[4] === undefined ? 1 : rgb[4].endsWith('%') ? parseFloat(rgb[4]) / 100 : Number(rgb[4])
    return [Number(rgb[1]) / 255, Number(rgb[2]) / 255, Number(rgb[3]) / 255, alpha]
  }
  if (value.startsWith('#')) return hexToRgba(value)
  const hex = cssColorToHex(value)
  return hex ? hexToRgba(hex) : null
}

/** A literal paint value; expressions resolve to undefined, since the engine has no data-driven styling. */
function literal<T>(value: unknown, kind: 'string' | 'number'): T | undefined {
  return typeof value === kind ? (value as T) : undefined
}

function color(value: unknown, opacity: unknown): Rgba {
  const css = literal<string>(value, 'string')
  const rgba = (css && cssColorToRgba(css)) || FALLBACK
  const alpha = literal<number>(opacity, 'number') ?? 1
  return [rgba[0], rgba[1], rgba[2], rgba[3] * alpha]
}

/**
 * A MapLibre `line`, `fill` or `circle` layer as ImmersiveMap styles. An
 * ImmersiveMap layer draws every geometry its source holds, so the styles for
 * the other geometry types are transparent. Null for any other layer type.
 */
export function translateLayer(configuration: {
  type: string
  paint?: Record<string, unknown>
  minzoom?: number
  maxzoom?: number
}): TranslatedLayer | null {
  const paint = configuration.paint ?? {}
  const hidden: TranslatedLayer = {
    polygonStyle: { fillColor: TRANSPARENT, strokeColor: TRANSPARENT, strokeWidthPoints: 0 },
    polylineStyle: { color: TRANSPARENT, widthPoints: 0 },
    pointStyle: { color: TRANSPARENT, radiusPoints: 0, strokeColor: TRANSPARENT, strokeWidthPoints: 0 },
  }
  const zoomRange = configuration.minzoom !== undefined || configuration.maxzoom !== undefined
    ? ([configuration.minzoom ?? 0, configuration.maxzoom ?? 24] as const)
    : undefined

  switch (configuration.type) {
    case 'line':
      return {
        ...hidden,
        polylineStyle: {
          color: color(paint['line-color'], paint['line-opacity']),
          widthPoints: literal<number>(paint['line-width'], 'number') ?? 2,
        },
        zoomRange,
      }
    case 'fill': {
      const fill = color(paint['fill-color'], paint['fill-opacity'])
      const outline = paint['fill-outline-color']
      return {
        ...hidden,
        polygonStyle: {
          fillColor: fill,
          strokeColor: outline ? color(outline, paint['fill-opacity']) : TRANSPARENT,
          strokeWidthPoints: outline ? 1 : 0,
        },
        zoomRange,
      }
    }
    case 'circle':
      return {
        ...hidden,
        pointStyle: {
          color: color(paint['circle-color'], paint['circle-opacity']),
          radiusPoints: literal<number>(paint['circle-radius'], 'number') ?? 5,
          strokeColor: color(paint['circle-stroke-color'] ?? '#ffffff', paint['circle-stroke-opacity']),
          strokeWidthPoints: literal<number>(paint['circle-stroke-width'], 'number') ?? 0,
        },
        zoomRange,
      }
    default:
      return null
  }
}
