import { cssColorToHex } from '@/lib/color/color-convert'
import { hslToHex } from '@/lib/color/color-tint'

/** A colour as ImmersiveMap takes it: red, green, blue and alpha in 0...1. */
export type Rgba = [number, number, number, number]
export type Rgb = [number, number, number]

function hexToRgba(hex: string): Rgba | null {
  const digits = hex.replace('#', '')
  const full = digits.length <= 4 ? [...digits].map(d => d + d).join('') : digits
  if (!/^[0-9a-f]{6}([0-9a-f]{2})?$/i.test(full)) return null
  const channel = (i: number) => parseInt(full.slice(i, i + 2), 16) / 255
  return [channel(0), channel(2), channel(4), full.length === 8 ? channel(6) : 1]
}

function alphaOf(value: string | undefined): number {
  if (value === undefined) return 1
  return value.endsWith('%') ? parseFloat(value) / 100 : Number(value)
}

export function cssColorToRgba(value: string): Rgba | null {
  const rgb = value.match(/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:[,\s/]+([\d.]+%?))?\s*\)$/i)
  if (rgb) return [Number(rgb[1]) / 255, Number(rgb[2]) / 255, Number(rgb[3]) / 255, alphaOf(rgb[4])]
  const hsl = value.match(/^hsla?\(\s*(-?[\d.]+)[,\s]+([\d.]+)%[,\s]+([\d.]+)%(?:[,\s/]+([\d.]+%?))?\s*\)$/i)
  if (hsl) {
    const [r, g, b] = hexToRgba(hslToHex(Number(hsl[1]), Number(hsl[2]), Number(hsl[3])))!
    return [r, g, b, alphaOf(hsl[4])]
  }
  if (value.startsWith('#')) return hexToRgba(value)
  const hex = cssColorToHex(value)
  return hex ? hexToRgba(hex) : null
}

export function rgbOf(color: Rgba): Rgb {
  return [color[0], color[1], color[2]]
}

export function mixRgba(a: Rgba, b: Rgba, amount: number): Rgba {
  return a.map((channel, i) => channel + (b[i] - channel) * amount) as Rgba
}
