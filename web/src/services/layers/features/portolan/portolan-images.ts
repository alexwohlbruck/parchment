/**
 * Portolan marker/bullet image baking.
 *
 * Marker dots, bundle pills and route bullets are canvas-drawn the first
 * time a layer asks for them (the map's missing-image drawer), so any feed's colors
 * and labels work with no sprite sheet. Ids are content-addressed —
 * dots-<hex@off;…>, pill-<span>, blt-<hex>-<shape>-<label>,
 * row-<blt|blt|…> — so a repeated request is a cache hit inside MapLibre.
 *
 * Structural port of portolan/web/src/views/MapView.vue:643-836 (images)
 * and :559-580 (estRows). All images render at 2x (pixelRatio 2); sizes
 * are CSS px at full zoom (z14+, where the slot pitch is its full 6 px).
 */
import { DIM_SUFFIX } from './portolan-expressions'

// dot diameter; also the pill height and its corner radius x2
const DOT_D = 7

// Bullet OUTLINES are curation (portolan style docs, `shape:` on a route
// or agency) with circle as the default. Non-circular outlines need a
// wider box to hold the same glyphs — a diamond's inscribed rectangle is
// barely half its width — so each shape declares how much it must grow.
const SHAPE_PAD: Record<string, number> = {
  circle: 1,
  square: 1,
  rounded: 1,
  notch: 1,
  hexagon: 1.18,
  octagon: 1.06,
  diamond: 1.42,
  triangle: 1.6,
}

function shapePath(ctx: CanvasRenderingContext2D, shape: string, w: number, h: number) {
  const cx = w / 2
  const cy = h / 2
  const poly = (pts: [number, number][]) => {
    ctx.moveTo(pts[0][0], pts[0][1])
    for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1])
    ctx.closePath()
  }
  switch (shape) {
    case 'square':
      ctx.rect(0, 0, w, h)
      return
    case 'rounded':
      ctx.roundRect(0, 0, w, h, Math.min(4, h / 3))
      return
    case 'notch':
      // three square corners and the TOP-RIGHT rounded — Mexico City's
      // house style. Radii run [tl, tr, br, bl].
      ctx.roundRect(0, 0, w, h, [0, Math.min(6, h / 2), 0, 0])
      return
    case 'diamond':
      poly([[cx, 0], [w, cy], [cx, h], [0, cy]])
      return
    case 'triangle':
      poly([[cx, 0], [w, h], [0, h]])
      return
    case 'hexagon': {
      const i = w * 0.25
      poly([[i, 0], [w - i, 0], [w, cy], [w - i, h], [i, h], [0, cy]])
      return
    }
    case 'octagon': {
      const i = Math.min(w, h) * 0.29
      poly([[i, 0], [w - i, 0], [w, i], [w, h - i], [w - i, h], [i, h], [0, h - i], [0, i]])
      return
    }
    default:
      ctx.arc(cx, cy, Math.min(w, h) / 2, 0, Math.PI * 2)
  }
}

// perceived luminance — yellow bullets (N/Q/R/W) need dark glyphs
const lumaOf = (hex: string) => {
  const n = parseInt(hex, 16)
  return 0.299 * (n >> 16) + 0.587 * ((n >> 8) & 255) + 0.114 * (n & 255)
}

/** One bullet as a canvas: MTA-style circle for 1-2 char labels, a
 *  rounded-corner word pill (the Chicago 'Red'/'Brown' shape) for longer. */
/** How far a not-running bullet steps back. Matches the stop list's
 *  `opacity-40`, so the two views fade a line by the same amount. */
const DIM_ALPHA = 0.4

// Every image ends in getImageData, so keep the canvases off the GPU: a
// read back from an accelerated canvas stalls on the GPU each time.
function context2d(cv: HTMLCanvasElement): CanvasRenderingContext2D {
  return cv.getContext('2d', { willReadFrequently: true })!
}

const bullets = new Map<string, HTMLCanvasElement | null>()

function bulletCanvas(id: string): HTMLCanvasElement | null {
  if (!bullets.has(id)) bullets.set(id, drawBullet(id))
  return bullets.get(id)!
}

function drawBullet(id: string): HTMLCanvasElement | null {
  // A line that is not running here is drawn, not dropped: a rider looks
  // for the bullet they know, and its absence reads as "wrong station"
  // rather than "not now". Faded says the second thing. Matches the stop
  // list, which fades the same bullet rather than removing it.
  const dim = id.endsWith(DIM_SUFFIX)
  const m = (dim ? id.slice(0, -DIM_SUFFIX.length) : id)
    .match(/^blt-([0-9a-fA-F]{6})-([a-z]*)-(.+)$/)
  if (!m) return null
  const hex = m[1]
  const shape = m[2] || 'circle'
  const label = m[3]
  const h = 14
  const cv = document.createElement('canvas')
  cv.width = 2
  cv.height = 2
  let ctx = context2d(cv)
  ctx.font = '600 9.5px system-ui, sans-serif'
  const tw = ctx.measureText(label).width
  // 1:1 for one or two glyphs, a pill once it is a word — and whatever
  // the outline needs on top of that
  const compact = label.length <= 2
  const pad = SHAPE_PAD[shape] ?? 1
  const w = Math.ceil((compact ? h : Math.ceil(tw) + 9) * pad)
  const hh = Math.ceil(h * (shape === 'triangle' ? 1.15 : 1))
  cv.width = w * 2
  cv.height = hh * 2
  ctx = context2d(cv)
  ctx.scale(2, 2)
  // Faded whole — fill and numeral together — so the bullet keeps its
  // shape and stays legible while plainly stepping back.
  if (dim) ctx.globalAlpha = DIM_ALPHA
  ctx.fillStyle = '#' + hex
  ctx.beginPath()
  if (!compact && (shape === 'circle' || !SHAPE_PAD[shape])) ctx.roundRect(0, 0, w, hh, 3.5)
  else shapePath(ctx, shape, w, hh)
  ctx.fill()
  ctx.fillStyle = lumaOf(hex) > 160 ? '#111111' : '#ffffff'
  ctx.font = '600 9.5px system-ui, sans-serif'
  ctx.textAlign = 'center'
  ctx.textBaseline = 'middle'
  // a triangle's usable area sits low; everything else centres
  ctx.fillText(label, w / 2, hh / 2 + (shape === 'triangle' ? 2.5 : 0.5))
  return cv
}

/** Draw the image for a content-addressed id, or null when the id is not
 *  one of ours (lets the map's other image drawers answer it). */
export function drawPortolanImage(id: string): ImageData | null {
  const cv = document.createElement('canvas')
  const draw = (w: number, h: number) => {
    cv.width = w * 2
    cv.height = h * 2
    const ctx = context2d(cv)
    ctx.scale(2, 2)
    return ctx
  }
  let m: RegExpMatchArray | null
  if ((m = id.match(/^dots-(.+)$/))) {
    // one dot per stopping line: "hex@off;hex@off…", each circle at its
    // ribbon's slot offset from the marker anchor. The offset is baked
    // into the image so icon-rotate carries it to the correct side of
    // the corridor; icon-size then scales image AND offset together.
    const dots = m[1].split(';').map(s => {
      const [hex, off] = s.split('@')
      return { hex: /^[0-9a-fA-F]{6}$/.test(hex) ? hex : '888888', off: parseFloat(off) || 0 }
    })
    const reach = Math.max(...dots.map(d => Math.abs(d.off)))
    const w = DOT_D + 2 * reach
    const ctx = draw(w, DOT_D)
    for (const d of dots) {
      ctx.fillStyle = '#' + d.hex
      ctx.beginPath()
      ctx.arc(w / 2 + d.off, DOT_D / 2, DOT_D / 2, 0, Math.PI * 2)
      ctx.fill()
    }
    return ctx.getImageData(0, 0, cv.width, cv.height)
  }
  if ((m = id.match(/^pill-([\d.]+)$/))) {
    // lines that fill the whole bundle: a white pill lying ACROSS it
    const span = parseFloat(m[1])
    const w = span + DOT_D + 2
    const h = DOT_D + 2
    const ctx = draw(w, h)
    ctx.fillStyle = '#ffffff'
    ctx.strokeStyle = 'rgba(10,10,16,0.55)'
    ctx.lineWidth = 1
    ctx.beginPath()
    ctx.roundRect(1, 1.5, w - 2, DOT_D, DOT_D / 2)
    ctx.fill()
    ctx.stroke()
    return ctx.getImageData(0, 0, cv.width, cv.height)
  }
  if ((m = id.match(/^row-(.+)$/))) {
    // a whole bullet strip composed into one image. Past 8 bullets the
    // strip wraps into balanced centered rows — never truncate a strip;
    // that lies about who stops here. The icon anchors 'top', so extra
    // rows grow downward.
    const parts = m[1]
      .split('|')
      .map(bulletCanvas)
      .filter(Boolean) as HTMLCanvasElement[]
    if (!parts.length) return null
    const gap = 3 * 2
    const nrows = Math.ceil(parts.length / 8)
    const per = Math.ceil(parts.length / nrows)
    const rows: HTMLCanvasElement[][] = []
    for (let i = 0; i < parts.length; i += per) rows.push(parts.slice(i, i + per))
    const rowW = (r: HTMLCanvasElement[]) => r.reduce((a, c) => a + c.width, 0) + gap * (r.length - 1)
    const w = Math.max(...rows.map(rowW))
    const rowH = Math.max(...parts.map(c => c.height))
    const vgap = 2 * 2
    cv.width = w
    cv.height = rowH * rows.length + vgap * (rows.length - 1)
    const ctx = context2d(cv)
    let y = 0
    for (const r of rows) {
      let x = Math.round((w - rowW(r)) / 2)
      for (const c of r) {
        ctx.drawImage(c, x, y)
        x += c.width + gap
      }
      y += rowH + vgap
    }
    return ctx.getImageData(0, 0, cv.width, cv.height)
  }
  if (id.startsWith('blt-')) {
    const single = bulletCanvas(id)
    return single
      ? context2d(single).getImageData(0, 0, single.width, single.height)
      : null
  }
  return null
}

// ── label wrap estimation (MapView.vue:536-580) ────────────────────────
// How many lines a name wraps to: simulate MapLibre's shaping instead of
// counting characters, because BOTH directions of error show — undercount
// and the bullet strip lands ON a wrapped line, overcount and it floats
// in a hole below the name. MapLibre's determineLineBreaks fills lines
// evenly against totalWidth / ceil(totalWidth / maxWidth), so take its
// own line count: ceil(total advance / max width), bounded by how many
// break opportunities the name actually offers.
const BREAKABLE = new Set([
  0x0a, 0x20, 0x26, 0x29, 0x2b, 0x2d, 0x2f, 0xad, 0xb7, 0x200b, 0x2010, 0x2013, 0x2027,
])
const BREAKABLE_BEFORE = new Set([0x28]) // a break may precede "("
const MAX_ROWS = 4 // as far as the bullet-offset table reaches
let measureCtx: CanvasRenderingContext2D | null = null

/**
 * Turn a MapLibre font stack into a CSS font the canvas can measure with.
 * "Geist SemiBold" is a family plus a weight, not a CSS family, so the
 * modifiers have to come off the end and become weight and style or the
 * measurement runs in the wrong face entirely.
 */
/** What the atlas measured with, kept as the fallback when no basemap
 *  font is available yet. */
const MEASURE_FONT = '500 100px "Geist Sans", system-ui, sans-serif'

/**
 * The glyph stacks are named for the family; the webfont is named for the
 * @fontsource package. They are not the same string, and a canvas asked for
 * the wrong one silently measures a substitute.
 */
const CSS_FAMILY: Record<string, string> = { Geist: 'Geist Sans' }

export function cssFontFor(stack: string[], sizePx = 100): string {
  const name = stack[0] ?? 'Geist Medium'
  const words = name.split(/\s+/)
  const WEIGHTS: Record<string, number> = {
    Thin: 100, Light: 300, Regular: 400, Book: 400, Medium: 500,
    SemiBold: 600, Semibold: 600, Bold: 700, Black: 900,
  }
  let style = ''
  let weight = 400
  while (words.length > 1) {
    const last = words[words.length - 1]
    if (last === 'Italic' || last === 'Oblique') {
      style = 'italic'
      words.pop()
    } else if (WEIGHTS[last] !== undefined) {
      weight = WEIGHTS[last]
      words.pop()
    } else break
  }
  const family = words.join(' ')
  const css = CSS_FAMILY[family] ?? family
  return `${style} ${weight} ${sizePx}px "${css}", system-ui, sans-serif`.trim()
}

/**
 * How many rows MapLibre will shape this name into.
 *
 * It has to measure the face the map actually draws: predicting rows in
 * a wider font than the one on screen reports a wrap that never happens,
 * and the bullet strip — which hangs below the LAST row — drops a whole
 * line clear of a name that fits on one.
 */
/** Both engines shape with glyphs whose advance is given at a 24 px em —
 *  the same unit `text-max-width` (10 em) is compared against. */
export const ONE_EM = 24

/** text-max-width, in ems: neither label layer overrides the default. */
const MAX_EM = 10

/** How many places this name may break at. An unbreakable name overruns
 *  its max width on one line rather than splitting mid-word, so this
 *  bounds the row count from above. */
function breakOpportunities(text: string): number {
  let breaks = 0
  for (let i = 0; i < text.length - 1; i++) {
    if (BREAKABLE.has(text.charCodeAt(i)) || BREAKABLE_BEFORE.has(text.charCodeAt(i + 1))) breaks++
  }
  return breaks
}

/**
 * How many rows the renderer will shape this name into, measured with the
 * renderer's OWN glyph advances.
 *
 * This is the answer, where estRows below is a guess. The map does not
 * shape with a font the browser has; it shapes with SDF glyphs served by
 * the style's glyph endpoint, and a canvas asked for "DIN Pro" or
 * "Roboto Medium" measures whatever the system substitutes instead —
 * wider or narrower by a few per cent, which is exactly enough to move a
 * borderline name across the wrap threshold in either direction. Both
 * directions show: undercount and the bullet strip draws ON the second
 * line, overcount and it floats a line clear of a name that fitted.
 *
 * The advances handed in come from the glyphs the engine has already
 * loaded for this very font stack, so the arithmetic here is the
 * arithmetic MapLibre's determineLineBreaks does — no substitution, no
 * slack, no tuning.
 *
 * null when any character of the name has no glyph loaded yet: a
 * half-measured name is worse than an honest estimate, and the caller
 * falls back to the canvas until the range arrives.
 */
export function estRowsFromAdvances(
  name: string,
  advanceOf: (code: number) => number | undefined,
): number | null {
  const text = name.trim()
  if (!text) return 1
  let width = 0
  for (const ch of text) {
    const advance = advanceOf(ch.codePointAt(0)!)
    if (advance === undefined) return null
    width += advance
  }
  const rows = Math.ceil(width / (MAX_EM * ONE_EM))
  return Math.max(1, Math.min(MAX_ROWS, rows, breakOpportunities(text) + 1))
}

export function estRows(name: string, cssFont = MEASURE_FONT): number {
  const ctx = (measureCtx ||= document.createElement('canvas').getContext('2d')!)
  if (ctx.font !== cssFont) ctx.font = cssFont
  // text-max-width is 10 em, measured here at 1 em = 100 px.
  //
  // The slack matters. This canvas can only measure a face the BROWSER
  // has, while the map shapes with glyphs from our own glyph endpoint.
  // Those are now the same typeface — parchment loads Geist Sans at the
  // weights the stacks are built from, so the substitution this used to
  // suffer is gone — but they are still not the same rasteriser, and a
  // browser face and an SDF differ by a fraction of a per cent.
  // Measuring wide means predicting a wrap that never happens, and the
  // bullet strip — which hangs below the last row — then floats a whole
  // line clear of a name that fitted. Erring the other way costs a few
  // pixels of overlap on a genuinely borderline name, which is much the
  // smaller sin, so only wrap when the name clears the limit decisively.
  const maxW = MAX_EM * 100 * 1.12
  const text = name.trim()
  if (!text) return 1
  // MapLibre sums every glyph's advance, spaces included, then divides
  const rows = Math.ceil(ctx.measureText(text).width / maxW)
  return Math.max(1, Math.min(MAX_ROWS, rows, breakOpportunities(text) + 1))
}
