import { hslToHex } from '@/lib/color/color-tint'

export function rgbToHex(rgb: string): string {
  // Match rgb(r g b) or rgba(r g b a) or rgb(r, g, b) (commas optional, CSS Color 4)
  const m =
    rgb.match(/rgba?\(\s*(\d+)\s+(\d+)\s+(\d+)/i) ??
    rgb.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/i)
  if (!m) return '#04CB63'
  const r = Number(m[1]).toString(16).padStart(2, '0')
  const g = Number(m[2]).toString(16).padStart(2, '0')
  const b = Number(m[3]).toString(16).padStart(2, '0')
  return `#${r}${g}${b}`
}

/**
 * Normalise any CSS colour the browser can parse down to hex.
 *
 * The palette is authored in `oklch()`, and browsers disagree about what
 * `getComputedStyle().color` hands back for it — Chrome tends to return
 * `rgb(...)`, Firefox returns `oklch(...)` verbatim. Painting a single pixel
 * and reading it back sidesteps the difference entirely, and covers whatever
 * colour syntax lands here next.
 */
export function cssColorToHex(value: string): string | null {
  if (value.startsWith('rgb')) return rgbToHex(value)

  const canvas = document.createElement('canvas')
  canvas.width = 1
  canvas.height = 1
  const ctx = canvas.getContext('2d')
  if (!ctx) return null

  // An unparseable colour leaves fillStyle at its default, which would
  // silently paint every unknown token black — so check that it took.
  ctx.fillStyle = '#000000'
  ctx.fillStyle = value
  if (ctx.fillStyle === '#000000' && !/^(#000000|black|rgb\(0, 0, 0\))$/i.test(value)) {
    return null
  }

  ctx.fillRect(0, 0, 1, 1)
  const [r, g, b] = ctx.getImageData(0, 0, 1, 1).data
  const toHex = (n: number) => n.toString(16).padStart(2, '0')
  return `#${toHex(r)}${toHex(g)}${toHex(b)}`
}

export function hexToHsl(hex: string) {
  hex = hex.replace('#', '')
  // Expand 3-char shorthand (e.g. "abc" → "aabbcc")
  if (hex.length === 3) hex = hex[0] + hex[0] + hex[1] + hex[1] + hex[2] + hex[2]
  const bigint = parseInt(hex, 16)
  const r = (bigint >> 16) & 255
  const g = (bigint >> 8) & 255
  const b = bigint & 255
  const rP = r / 255
  const gP = g / 255
  const bP = b / 255
  const max = Math.max(rP, gP, bP)
  const min = Math.min(rP, gP, bP)
  let h = 0
  let s = 0
  const l = (max + min) / 2
  if (max !== min) {
    const d = max - min
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min)
    switch (max) {
      case rP:
        h = (gP - bP) / d + (gP < bP ? 6 : 0)
        break
      case gP:
        h = (bP - rP) / d + 2
        break
      case bP:
        h = (rP - gP) / d + 4
        break
    }
    h /= 6
  }
  return { h: h * 360, s: s * 100, l: l * 100 }
}

export function adjustLightness(hex: string, delta: number) {
  const { h, s, l } = hexToHsl(hex)
  const newL = Math.max(0, Math.min(100, l + delta))
  return hslToHex(h, s, newL)
}

/**
 * Parse Tailwind/theme HSL string to hex.
 * Supports "hsl(H S% L%)" (space-separated, no commas) and "hsl(H, S%, L%)".
 */
export function themeHslToHex(hslString: string): string | null {
  if (!hslString || typeof hslString !== 'string') return null
  const trimmed = hslString.trim()
  // Space-separated: hsl(221.2 83.2% 53.3%)
  const spaceMatch = trimmed.match(/hsl\(\s*([\d.]+)\s+([\d.]+)%\s+([\d.]+)%\s*\)/)
  if (spaceMatch) {
    const h = Number(spaceMatch[1])
    const s = Number(spaceMatch[2])
    const l = Number(spaceMatch[3])
    if (!Number.isNaN(h) && !Number.isNaN(s) && !Number.isNaN(l))
      return hslToHex(h, s, l)
  }
  // Comma-separated: hsl(221.2, 83.2%, 53.3%)
  const commaMatch = trimmed.match(/hsl\(\s*([\d.]+)\s*,\s*([\d.]+)%\s*,\s*([\d.]+)%\s*\)/)
  if (commaMatch) {
    const h = Number(commaMatch[1])
    const s = Number(commaMatch[2])
    const l = Number(commaMatch[3])
    if (!Number.isNaN(h) && !Number.isNaN(s) && !Number.isNaN(l))
      return hslToHex(h, s, l)
  }
  return null
}
