import { deflateSync } from 'node:zlib'
import { rasterAttribution, rasterCredits } from '../../server/src/lib/tiles/raster-tile'
import { OUTDOORS_BACKGROUND, isOutdoors, paintRelief } from './watch-outdoors'

/**
 * 31i's raster tiles, as `ios/scripts/watch-test-tiles.py` draws them: each tile shows its z/x/y on a grid with a red
 * border, so seams and scaled parents are visible. Never a public tile server.
 */
export const MANIFEST = {
  version: 'test-1',
  variants: ['watch-light', 'watch-dark', ...Object.keys(OUTDOORS_BACKGROUND)],
  tileSize: 256,
  scales: [1, 2],
  minZoom: 0,
  maxZoom: 18,
  template: '/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.png',
  background: { 'watch-light': '#e8e4dc', 'watch-dark': '#1c1c1e', ...OUTDOORS_BACKGROUND },
  attribution: 'Test tiles',
  credits: ['Test tiles'],
}

/**
 * The manifest and tiles of a real `parchment-render` (`--raster <url>`), shaped as the API serves them, so the
 * watches draw production's map without a session on it. Upstream paths drop `/raster`.
 */
export async function renderedResponse(path: string, accept: string | null, renderer: string): Promise<Response> {
  if (path === '/tiles/raster/manifest' || path === '/manifest.json') {
    const res = await fetch(`${renderer}/manifest`)
    if (!res.ok) return new Response('renderer unavailable', { status: 503, headers: { 'retry-after': '5' } })
    const { version, variants, background } = (await res.json()) as { version: string; variants: string[]; background: Record<string, string> }
    return Response.json({ ...MANIFEST, version, variants, background, template: MANIFEST.template.replace('.png', '.webp'), attribution: rasterAttribution(variants), credits: rasterCredits(variants) })
  }
  const format = accept && !/image\/webp|\*\/\*/.test(accept) ? '.png' : '$1'
  const res = await fetch(`${renderer}${path.replace('/tiles/raster/', '/tiles/').replace(/(\.webp|\.png)$/, format)}`)
  return new Response(res.body, { status: res.status, headers: res.headers })
}

export const TILE_PATH = /^\/tiles\/raster\/([^/]+)\/([^/]+)\/(\d)\/(\d+)\/(\d+)\/(\d+)\.(png|webp)$/

const cache = new Map<string, Uint8Array<ArrayBuffer>>()

export function tileResponse(path: string): Response {
  const m = TILE_PATH.exec(path)
  if (!m) return new Response('not found', { status: 404 })
  const variant = m[2]
  const [scale, z, x, y] = m.slice(3, 7).map(Number)
  if (z > MANIFEST.maxZoom || x >= 2 ** z || y >= 2 ** z || !MANIFEST.scales.includes(scale) || !MANIFEST.variants.includes(variant)) {
    return new Response('out of range', { status: 404 })
  }
  const look = isOutdoors(variant) ? variant : 'watch'
  const key = `${look}/${scale}/${z}/${x}/${y}`
  let png = cache.get(key)
  if (!png) {
    png = renderTile(z, x, y, scale, variant)
    cache.set(key, png)
  }
  return new Response(png, {
    headers: { 'content-type': 'image/png', 'cache-control': 'private, max-age=2592000, immutable' },
  })
}

const GLYPHS: Record<string, string[]> = {
  '0': ['01110', '10001', '10011', '10101', '11001', '10001', '01110'],
  '1': ['00100', '01100', '00100', '00100', '00100', '00100', '01110'],
  '2': ['01110', '10001', '00001', '00010', '00100', '01000', '11111'],
  '3': ['11110', '00001', '00001', '01110', '00001', '00001', '11110'],
  '4': ['00010', '00110', '01010', '10010', '11111', '00010', '00010'],
  '5': ['11111', '10000', '11110', '00001', '00001', '10001', '01110'],
  '6': ['00110', '01000', '10000', '11110', '10001', '10001', '01110'],
  '7': ['11111', '00001', '00010', '00100', '01000', '01000', '01000'],
  '8': ['01110', '10001', '10001', '01110', '10001', '10001', '01110'],
  '9': ['01110', '10001', '10001', '01111', '00001', '00010', '01100'],
  z: ['00000', '00000', '11111', '00010', '00100', '01000', '11111'],
  m: ['00000', '00000', '11010', '10101', '10101', '10101', '10101'],
  f: ['00110', '01001', '01000', '11100', '01000', '01000', '01000'],
  t: ['01000', '01000', '11100', '01000', '01000', '01001', '00110'],
  '/': ['00001', '00010', '00010', '00100', '01000', '01000', '10000'],
}

export type Rgb = [number, number, number]

function hslToRgb(h: number, l: number, s: number): Rgb {
  const a = s * Math.min(l, 1 - l)
  const f = (n: number) => {
    const k = (n + h * 12) % 12
    return Math.round(255 * (l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1))))
  }
  return [f(0), f(8), f(4)]
}

/** The numbered grid tile; an outdoors variant adds relief and contours under the numbers, and its unit below them. */
export function renderTile(z: number, x: number, y: number, scale: number, variant = 'watch-light'): Uint8Array<ArrayBuffer> {
  const px = 256 * scale
  const pixels = new Uint8Array(px * px * 3)
  const set = (cx: number, cy: number, [r, g, b]: Rgb) => {
    if (cx < 0 || cy < 0 || cx >= px || cy >= px) return
    const i = (cy * px + cx) * 3
    pixels[i] = r
    pixels[i + 1] = g
    pixels[i + 2] = b
  }
  const fill = (x0: number, y0: number, w: number, h: number, color: Rgb) => {
    for (let cy = y0; cy < y0 + h; cy++) for (let cx = x0; cx < x0 + w; cx++) set(cx, cy, color)
  }
  const base = hslToRgb((z * 0.13) % 1, 0.28, 0.45)
  const faint: Rgb = base.map((c) => Math.round(c + (255 - c) * 0.16)) as Rgb
  const white: Rgb = [255, 255, 255]
  fill(0, 0, px, px, base)
  if (isOutdoors(variant)) paintRelief(variant, z, x, y, px, set)
  const step = px / 8
  for (let i = 1; i < 8; i++) {
    fill(i * step, 0, 1, px, faint)
    fill(0, i * step, px, 1, faint)
  }
  fill(px / 2, 0, scale, px, white)
  fill(0, px / 2, px, scale, white)
  const border = 2 * scale
  const red: Rgb = [255, 80, 80]
  fill(0, 0, px, border, red)
  fill(0, px - border, px, border, red)
  fill(0, 0, border, px, red)
  fill(px - border, 0, border, px, red)

  const text = (value: string, centerY: number, size: number) => {
    const width = value.length * 6 * size - size
    let left = Math.round(px / 2 - width / 2)
    const top = Math.round(centerY - (7 * size) / 2)
    for (const char of value) {
      GLYPHS[char]?.forEach((row, ry) =>
        [...row].forEach((bit, rx) => bit === '1' && fill(left + rx * size, top + ry * size, size, size, white)),
      )
      left += 6 * size
    }
  }
  text(`z${z}`, px / 2 - 30 * scale, 6 * scale)
  text(`${x}/${y}`, px / 2 + 30 * scale, 3 * scale)
  if (isOutdoors(variant)) text(variant.endsWith('-ft') ? 'ft' : 'm', px / 2 + 60 * scale, 3 * scale)
  return encodePng(px, px, pixels)
}

const CRC_TABLE = Array.from({ length: 256 }, (_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c >>> 0
})

function crc32(bytes: Uint8Array): number {
  let c = 0xffffffff
  for (const byte of bytes) c = CRC_TABLE[(c ^ byte) & 0xff] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}

function chunk(type: string, data: Uint8Array): Uint8Array {
  const out = new Uint8Array(12 + data.length)
  const view = new DataView(out.buffer)
  view.setUint32(0, data.length)
  out.set(new TextEncoder().encode(type), 4)
  out.set(data, 8)
  view.setUint32(8 + data.length, crc32(out.subarray(4, 8 + data.length)))
  return out
}

/** An 8-bit RGB PNG, unfiltered. */
export function encodePng(width: number, height: number, rgb: Uint8Array): Uint8Array<ArrayBuffer> {
  const header = new Uint8Array(13)
  const view = new DataView(header.buffer)
  view.setUint32(0, width)
  view.setUint32(4, height)
  header.set([8, 2, 0, 0, 0], 8)
  const rows = new Uint8Array(height * (width * 3 + 1))
  for (let row = 0; row < height; row++) {
    rows.set(rgb.subarray(row * width * 3, (row + 1) * width * 3), row * (width * 3 + 1) + 1)
  }
  const parts = [
    new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(rows)),
    chunk('IEND', new Uint8Array()),
  ]
  const png = new Uint8Array(parts.reduce((n, p) => n + p.length, 0))
  let offset = 0
  for (const part of parts) {
    png.set(part, offset)
    offset += part.length
  }
  return png
}
