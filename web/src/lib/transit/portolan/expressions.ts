/**
 * Portolan expression and predicate logic — the pure half of the renderer.
 *
 * Structural port of the portolan atlas viewer; keep it diffable against
 * portolan/web/src/views/MapView.vue and portolan/web/src/lib/dynamic.ts
 * rather than rewriting idiomatically, so future atlas style changes can
 * be carried across. Line references are to those files.
 */

import type { PortolanStyleSet } from '@/types/portolan.types'

// MapLibre expressions are heterogeneous arrays; the style spec types add
// nothing here, so the atlas's `any` convention carries over.
export type Expr = any

// ── zoom bands (MapView.vue:37-44) ─────────────────────────────────────
// The pipeline emits one copy of the map per band, and exactly one band
// may be visible at a time or every ribbon doubles. band_min keys them.
export const BANDS = [
  { min: 15, max: 24, key: 15 },
  { min: 14, max: 15, key: 14 },
  { min: 13, max: 14, key: 13 },
  { min: 0, max: 13, key: 0 },
] as const

export const bandForZoom = (z: number) =>
  (BANDS.find(b => z >= b.min && z < b.max) ?? BANDS[BANDS.length - 1]).key

/**
 * Keeps the band that belongs to each tile's own zoom. A filter's `zoom` is
 * the tile's, so a coarser or finer tile shown while the right one loads
 * still draws its own copy instead of nothing.
 */
export const TILE_BAND_FILTER: Expr = [
  '==',
  ['get', 'band_min'],
  [
    'step',
    ['zoom'],
    BANDS.find(b => b.min === 0)!.key,
    ...BANDS.filter(b => b.min > 0)
      .sort((a, z) => a.min - z.min)
      .flatMap(b => [b.min, b.key]),
  ],
]

// ── ribbon offsets (MapView.vue:142-161) ───────────────────────────────
// Offsets live in DIFFERENT properties depending on the segment kind: a
// steady segment carries its slot offset in `offset_px` (off_from/off_to
// are 0), a transition carries the ease endpoints in off_from_px/
// off_to_px (offset_px is 0). Reading the transition pair for everything
// collapses every bundle onto one line.
export const zoomScaledOffset = (e: Expr): Expr => [
  'interpolate',
  ['linear'],
  ['zoom'],
  11,
  ['*', e, 0.5],
  14,
  e,
]
export const STEADY_OFFSET: Expr = zoomScaledOffset(['get', 'offset_px'])
// Transitions ease over ['line-progress']: the tiler ships each one whole into
// every tile it touches, so the fork reads progress straight off the tile.
export const TRANSITION_OFFSET: Expr = zoomScaledOffset([
  'interpolate',
  ['cubic-bezier', 0.4, 0, 0.6, 1],
  ['line-progress'],
  0,
  ['get', 'off_from_px'],
  1,
  ['get', 'off_to_px'],
])

// ── ribbon width/opacity (MapView.vue:357-381) ─────────────────────────
export const widthExpr = (w: Expr): Expr => [
  'interpolate',
  ['linear'],
  ['zoom'],
  10,
  ['*', 1.0, w],
  13,
  ['*', 2.0, w],
  15,
  ['*', 3.0, w],
  16,
  ['*', 3.6, w],
]

/** Ceilings over a feed's own class style. Ferry lanes fan out across a
 *  harbour, so at manifest weight they read as a solid band over the water. */
const MODE_CEILING: Record<string, { width: number; opacity: number }> = {
  ferry: { width: 0.45, opacity: 0.4 },
}

/** A class's width and opacity: the feed's manifest, held under the ceiling. */
export function modeStyle(st: PortolanStyleSet | null, mode: string): { width: number; opacity: number } {
  const m = st?.modes?.[mode]
  const cap = MODE_CEILING[mode]
  return {
    width: Math.min(m?.width ?? 1, cap?.width ?? Infinity),
    opacity: Math.min(m?.opacity ?? 1, cap?.opacity ?? Infinity),
  }
}

/** Per-class width and opacity matches. Absent classes fall through to 1;
 *  with no manifest and no ceiling a literal 1 — a match with zero
 *  branches is not a valid expression. */
export function modeExprs(st: PortolanStyleSet | null): { w: Expr; o: Expr } {
  const w: Expr[] = ['match', ['coalesce', ['get', 'mode'], '']]
  const o: Expr[] = ['match', ['coalesce', ['get', 'mode'], '']]
  const modes = new Set([...Object.keys(st?.modes ?? {}), ...Object.keys(MODE_CEILING)])
  modes.delete('unknown')
  for (const name of modes) {
    const m = modeStyle(st, name)
    w.push(name, m.width)
    o.push(name, m.opacity)
  }
  if (w.length === 2) return { w: 1, o: 1 }
  w.push(1)
  o.push(1)
  return { w, o }
}

export const RIBBON_COLOR: Expr = ['concat', '#', ['get', 'route_color']]

const MODE: Expr = ['coalesce', ['get', 'mode'], '']
export const IS_FERRY: Expr = ['==', MODE, 'ferry']
export const NOT_FERRY: Expr = ['!=', MODE, 'ferry']

/** How a ferry is drawn: the basemap's own ferry lane paint, so a route
 *  matched onto a lane reads as that lane rather than a second line
 *  beside it. Used when the basemap has no ferry layer to copy. */
export const FERRY_LINE = {
  color: '#4A9EDB',
  width: ['interpolate', ['linear'], ['zoom'], 10, 0.5, 14, 0.8] as Expr,
  dasharray: [2, 2],
  opacity: 0.5,
}

/**
 * The ribbon colour with its per-class opacity folded into the alpha
 * channel, so `line-opacity` can stay a constant.
 *
 * Mapbox refuses `line-occlusion-opacity` outright when `line-opacity`
 * carries data-driven styling — and ours does, because a class's opacity
 * comes from the feed's own style manifest. Moving that alpha into the
 * colour buys back the constant `line-opacity` the occlusion needs, and
 * paints exactly the same pixels.
 */
export const ribbonColorWithAlpha = (color: Expr, opacity: Expr): Expr => [
  'let',
  'c',
  ['to-rgba', color],
  [
    'rgba',
    ['at', 0, ['var', 'c']],
    ['at', 1, ['var', 'c']],
    ['at', 2, ['var', 'c']],
    opacity,
  ],
]

// ── service-time filter (MapView.vue:1526-1561) ────────────────────────
// hex digits with bit b set — the bit test as a match label set
export const HEX_BIT = [
  ['1', '3', '5', '7', '9', 'b', 'd', 'f'],
  ['2', '3', '6', '7', 'a', 'b', 'e', 'f'],
  ['4', '5', '6', '7', 'c', 'd', 'e', 'f'],
  ['8', '9', 'a', 'b', 'c', 'd', 'e', 'f'],
]
// acts is per-ROUTE: a semicolon-joined list of 42-char masks aligned
// with the routes CSV, so the test is ANY route slot awake — slots ride
// at stride 43 (42 chars + the ';').
export const ACTS_MAX_ROUTES = 16

/** Where one instant lives inside a 42-char weekly mask: the hex digit
 *  index and the digit values with that hour's bit set. 7 days x 6
 *  digits, Monday first, each day a big-endian 24-bit word with hour 0
 *  at the LSB — so an hour's digit sits at day*6 + (5 - floor(hour/4)),
 *  bit hour%4 of that digit. */
export function actsSlot(date: Date): { digit: number; hexDigits: string[] } {
  const day = (date.getDay() + 6) % 7 // JS Sunday=0 → portolan Monday=0
  const hour = date.getHours()
  return { digit: day * 6 + (5 - Math.floor(hour / 4)), hexDigits: HEX_BIT[hour % 4] }
}

/** MapLibre filter for "any member route awake at `date`", or null when
 *  no time is set. Empty/missing acts renders always-active — visible is
 *  the honest default when the calendar pass knows nothing. */
export function actsFilterExpr(date: Date | null): Expr | null {
  if (!date || Number.isNaN(date.getTime())) return null
  const { digit, hexDigits } = actsSlot(date)
  const acts: Expr = ['coalesce', ['get', 'acts'], '']
  const routeOn = (j: number): Expr => {
    const at = j * 43 + digit
    // a slot beyond the actual route count slices to '' → false, so the
    // fixed fan-out is inert past the feature's own routes
    return ['match', ['slice', acts, at, at + 1], hexDigits, true, false]
  }
  const tests = Array.from({ length: ACTS_MAX_ROUTES }, (_, j) => routeOn(j))
  return ['case', ['==', acts, ''], true, ['any', ...tests]]
}

/**
 * Filter clause for ONE route: this segment carries it, and — when a time
 * is given — it is that route's own hours that are awake here.
 *
 * The distinction is the whole point. `actsFilterExpr` asks whether ANY
 * route on a segment is running, which is right for the network view and
 * wrong for an isolated line: the 2 and the 3 share their track, so at an
 * hour when only the 2 runs, a "some route is awake" test draws the 3
 * down the full length of a line that is not running there.
 *
 * Reading one route's mask needs its slot in `acts`. The masks ride at a
 * fixed stride, so slicing is easy once the slot is known — but an
 * expression cannot count the commas in `routes`, and route ids are not
 * fixed width. The tile publishes the slot instead: `ridx` is
 * "A=00;C=01;E=02", searched with a leading ';' so "C=01" cannot match
 * inside "AC=07".
 *
 * Tiles predating `ridx` keep the union test rather than vanishing: an
 * old pyramid should draw a slightly generous route, not an empty map.
 */
export function routeFilterExpr(routeId: string, date: Date | null): Expr {
  // exact token match: ",A," inside ",A,C,E," never matches ",AC,"
  const carries: Expr = [
    'in',
    `,${routeId},`,
    ['concat', ',', ['coalesce', ['get', 'routes'], ''], ','],
  ]
  if (!date || Number.isNaN(date.getTime())) return carries

  const { digit, hexDigits } = actsSlot(date)
  const acts: Expr = ['coalesce', ['get', 'acts'], '']
  const ridx: Expr = ['concat', ';', ['coalesce', ['get', 'ridx'], '']]
  const needle = `;${routeId}=`
  const at: Expr = ['index-of', needle, ridx]
  // the two digits that follow the id name its slot; stride 43 = a
  // 42-char mask plus the ';' between masks
  const slot: Expr = [
    'to-number',
    ['slice', ridx, ['+', at, needle.length], ['+', at, needle.length + 2]],
  ]
  const digitAt: Expr = ['+', ['*', slot, 43], digit]
  const awake: Expr = [
    'match',
    ['slice', acts, digitAt, ['+', digitAt, 1]],
    hexDigits,
    true,
    false,
  ]
  return [
    'all',
    carries,
    [
      'case',
      // no calendar at all, or a tile that predates the index: fall back
      // to "any route here is awake", which is what the network draws
      ['==', acts, ''],
      true,
      ['<', at, 0],
      actsFilterExpr(date) ?? true,
      awake,
    ],
  ]
}

/** Filter clause hiding the disabled classes, or null when all are on. */
export function classFilterExpr(classesOff: Set<string>): Expr | null {
  if (!classesOff.size) return null
  return ['!', ['in', ['get', 'mode'], ['literal', [...classesOff]]]]
}

/** Combine a layer's structural filter (band/kind, recorded at creation)
 *  with the live time/class clauses. No clauses restores exactly the
 *  structural filter, so recombination is lossless (MapView.vue:1569). */
export function composeFilter(structural: Expr | null, clauses: Expr[]): Expr | null {
  if (!clauses.length) return structural
  return ['all', ...(structural ? [structural] : []), ...clauses]
}

// ── activity masks (dynamic.ts:28-95) ──────────────────────────────────
// 168 bits: 7 days x 24 hours, Monday first, hex as 7x6 chars, hour 0 =
// LSB of each day's word.

export function maskActive(mask: string, day: number, hour: number): boolean {
  const bits = parseInt(mask.slice(day * 6, day * 6 + 6), 16)
  return ((bits >>> hour) & 1) === 1
}

export const routesOf = (props: any): string[] =>
  String(props.routes ?? '')
    .split(',')
    .filter(Boolean)

/** A station is visible while ANY member route is (a) in an enabled
 *  class and (b) awake AT THIS STATION at the given instant. Stations
 *  carry per-route `acts` sampled from their snapped segments; the
 *  route-level mask is the fallback for entries without one (parchment
 *  has no activity endpoint, so `masks` is {} and missing acts renders
 *  always-active — the honest default). `date` null = the all-service
 *  map. Aligned arrays: routes[i] <-> modes[i] <-> acts[i]. */
export function stationVisible(
  props: Record<string, any>,
  masks: Record<string, string>,
  date: Date | null,
  classesOff: Set<string>,
): boolean {
  const routes = routesOf(props)
  if (routes.length === 0) return true
  const modes = String(props.modes ?? '').split(',')
  const acts = String(props.acts ?? '').split(';')
  const day = date ? (date.getDay() + 6) % 7 : 0
  const hour = date ? date.getHours() : 0
  return routes.some((r, i) => {
    if (classesOff.has(modes[i])) return false
    if (!date) return true
    const a = acts[i]
    if (a && a.length === 42) return maskActive(a, day, hour)
    const m = masks[r]
    return !m || maskActive(m, day, hour)
  })
}

/** Indices of a feature's routes that are awake at `date` AND in an
 *  enabled class — the subset a bullet strip should show. Returns null
 *  when nothing is filtered (reuse the original feature; no churn). */
export function activeRouteIdx(
  props: Record<string, any>,
  masks: Record<string, string>,
  date: Date | null,
  classesOff: Set<string>,
): number[] | null {
  const routes = routesOf(props)
  if (!routes.length || (!date && !classesOff.size)) return null
  const modes = String(props.modes ?? '').split(',')
  const acts = String(props.acts ?? '').split(';')
  const day = date ? (date.getDay() + 6) % 7 : 0
  const hour = date ? date.getHours() : 0
  const idx: number[] = []
  routes.forEach((r, i) => {
    if (classesOff.has(modes[i])) return
    if (date) {
      const a = acts[i]
      if (a && a.length === 42) {
        if (!maskActive(a, day, hour)) return
      } else {
        const m = masks[r]
        if (m && !maskActive(m, day, hour)) return
      }
    }
    idx.push(i)
  })
  return idx.length === routes.length ? null : idx
}

/**
 * Is this station still a stop, with only one route left on the map?
 *
 * A station survives isolation when the isolated route is among the ones
 * awake there — the same per-route test the ribbons use, applied to the
 * masks the station itself carries. That is what takes the stops and
 * their labels off the parts of a line that is not running at this hour:
 * the segment goes, and the stations along it go with it, rather than a
 * row of labels floating over blank ground.
 *
 * A station that names the route but carries no usable mask for it stays
 * — absence of a calendar is not absence of service.
 */
export function stationServesRoute(
  props: Record<string, any>,
  routeId: string,
  masks: Record<string, string>,
  date: Date | null,
): boolean {
  const routes = routesOf(props)
  const i = routes.indexOf(routeId)
  if (i < 0) return false
  if (!date) return true
  const acts = String(props.acts ?? '').split(';')
  const day = (date.getDay() + 6) % 7
  const hour = date.getHours()
  const own = acts[i]
  if (own && own.length === 42) return maskActive(own, day, hour)
  const m = masks[routeId]
  return !m || maskActive(m, day, hour)
}

// ── bullet strips (dynamic.ts:133-171) ─────────────────────────────────

/** Bullet image id for one route; the image itself is generated on
 *  demand by the map's missing-image drawer. */
export const bulletId = (label: string, hex: string, shape = '') =>
  `blt-${hex || '888888'}-${shape}-${label}`

// "FX"/"6X"/"7X" are express variants of a line the set already shows —
// Apple never bullets them separately, and neither does portolan
export const isVariantLabel = (l: string, all: string[]) =>
  l.length >= 2 && l.endsWith('X') && all.includes(l.slice(0, -1))

/** Marks a bullet as drawn for a line that is not running here now. Rides
 *  on the id because the strip is ONE composed image — there is no
 *  per-bullet paint property to fade. */
export const DIM_SUFFIX = '~'

/** Bullets a station label shows: EVERY distinct (label, color) pair,
 *  and only for classes where a bullet means something. No count cap —
 *  the strip renderer wraps long sets into rows instead of truncating.
 *
 *  `notRunning`, when given, is asked about each route by its index in the
 *  feature's own lists; the bullets it names come back suffixed. Two routes
 *  can share one bullet (a line and its express variant), and one of them
 *  running is enough to keep it lit. */
export function bulletIdsOf(
  p: any,
  notRunning?: (routeIndex: number) => boolean,
): string[] {
  const labels = String(p.labels ?? '').split(',')
  const colors = String(p.route_colors ?? '').split(',')
  const modes = String(p.modes ?? '').split(',')
  const shapes = String(p.shapes ?? '').split(',')
  const seen = new Set<string>()
  const out: string[] = []
  const dim = new Map<string, boolean>()
  labels.forEach((l, i) => {
    if (!l || l.length > 8) return
    if (modes[i] === 'regional' || modes[i] === 'bus') return
    if (isVariantLabel(l, labels)) return
    const id = bulletId(l, colors[i], shapes[i] ?? '')
    const off = notRunning ? notRunning(i) : false
    if (seen.has(id)) {
      if (!off) dim.set(id, false)
      return
    }
    seen.add(id)
    out.push(id)
    dim.set(id, off)
  })
  return out.map(id => (dim.get(id) ? id + DIM_SUFFIX : id))
}


// ── label colours (light map vs dark map) ──────────────────────────────

/**
 * 0..1 luminance of a CSS colour string, or null if it is not one.
 *
 * Parsed here rather than via a canvas: this has to be testable without a
 * browser, and the answer decides whether every station name is legible.
 */
export function luminanceOf(color: unknown): number | null {
  if (typeof color !== 'string') return null
  const c = color.trim().toLowerCase()
  let rgb: [number, number, number] | null = null

  const hex = /^#([0-9a-f]{3}|[0-9a-f]{6})$/.exec(c)
  if (hex) {
    const h = hex[1]
    const full = h.length === 3 ? h.split('').map(x => x + x).join('') : h
    rgb = [0, 2, 4].map(i => parseInt(full.slice(i, i + 2), 16) / 255) as [number, number, number]
  }

  const rgbm = /^rgba?\(([^)]+)\)$/.exec(c)
  if (rgbm) {
    const parts = rgbm[1].split(/[,\s/]+/).filter(Boolean).slice(0, 3)
    if (parts.length === 3) {
      rgb = parts.map(v => (v.endsWith('%') ? parseFloat(v) / 100 : parseFloat(v) / 255)) as [number, number, number]
    }
  }

  const hslm = /^hsla?\(([^)]+)\)$/.exec(c)
  if (hslm) {
    const parts = hslm[1].split(/[,\s/]+/).filter(Boolean)
    const h = parseFloat(parts[0]) / 360
    const sat = parseFloat(parts[1]) / 100
    const li = parseFloat(parts[2]) / 100
    const f = (n: number) => {
      const k = (n + h * 12) % 12
      const a = sat * Math.min(li, 1 - li)
      return li - a * Math.max(-1, Math.min(k - 3, Math.min(9 - k, 1)))
    }
    rgb = [f(0), f(8), f(4)]
  }

  if (!rgb || rgb.some(v => Number.isNaN(v))) return null
  return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]
}

/**
 * The ink a station name takes, on a dark map and on a light one.
 *
 * A cool slate rather than black — `hsl(222, 25%, 21%)` and its inverse,
 * which is `label_ink_strong` in the basemap's own token files. The two
 * letter the same kind of thing, a named place you are navigating to, and a
 * station in neutral black beside a basemap place name in slate reads as a
 * different map's label dropped on top. Written as hex because this value is
 * also compared for equality (`inkDark`) and passed to canvas.
 */
export const LABEL_TEXT_DARK_MAP = '#e9ebf2'
export const LABEL_TEXT_LIGHT_MAP = '#283043'

/**
 * Every colour the basemap letters its own labels with.
 *
 * Plural on purpose. Picking one "representative" layer is a coin toss: a
 * style's first road-ish label can be a one-way ARROW glyph, or a path
 * name in mid-tan that reads as neither light nor dark. The population is
 * stable where any single member is not.
 */
export function basemapTextColors(layers: any[]): string[] {
  const out: string[] = []
  for (const l of layers ?? []) {
    if (l?.type !== 'symbol' || String(l.id ?? '').startsWith('portolan-')) continue
    const c = l.paint?.['text-color']
    if (typeof c === 'string') out.push(c)
  }
  return out
}

/**
 * The source the basemap draws its own geometry from.
 *
 * Its fills and lines are the ground: whatever source paints those is the
 * basemap, and a symbol layer on any OTHER source is something drawn over
 * the map — an app's own overlay — whose colours say nothing about it.
 */
export function basemapSourceOf(layers: any[]): string | undefined {
  return (layers ?? []).find(
    l => (l?.type === 'fill' || l?.type === 'line') && !String(l.id ?? '').startsWith('portolan-'),
  )?.source
}

/**
 * What Mapbox Standard says about its own theme.
 *
 * Its basemap is an IMPORT: the layers that letter the streets are inside
 * the fragment and never appear in `getStyle().layers`, so there is no
 * background to read and no basemap label to poll — the style looks empty
 * to anything inspecting it from outside. What it does expose is the
 * `lightPreset` config the theme switch sets, which is the same dial its
 * own street names change colour on. Day and dawn letter dark; dusk and
 * night letter light.
 *
 * null when the value is not one of the four — an unknown preset must not
 * be read as "light" by falling through a boolean.
 */
export function darkFromLightPreset(preset: unknown): boolean | null {
  switch (String(preset ?? '').toLowerCase()) {
    case 'night':
    case 'dusk':
      return true
    case 'day':
    case 'dawn':
      return false
    default:
      return null
  }
}

/**
 * Is this style's basemap dark?
 *
 * The background colour decides, because it is the one piece of evidence
 * that is unambiguous, always a plain colour, and belongs to the basemap
 * rather than to anything drawn over it. A live map carries overlay layers
 * this module knows nothing about — one of them lettered in slate outvoted
 * an entire dark basemap and put black names on it.
 *
 * Only when there is no background — satellite, hybrid — does it fall to
 * the labels, and there only to labels that belong to the BASEMAP's own
 * source, so an overlay cannot vote. Bare imagery has neither, and reads
 * as dark: aerial is dark and busy, which is why maps draw light ink over
 * it. The theme that built the style is the last resort, and the one that
 * has been wrong before.
 */
export function styleIsDark(layers: any[], fallbackDark = false): boolean {
  for (const l of layers ?? []) {
    if (l?.type !== 'background' || String(l.id ?? '').startsWith('portolan-')) continue
    const lum = luminanceOf(l.paint?.['background-color'])
    if (lum !== null) return lum < 0.5
  }

  const basemapSource = basemapSourceOf(layers)

  // No fills or lines means nothing identifies the basemap's own source,
  // and an unattributable label is not evidence about the map under it —
  // that is how one slate-lettered overlay spoke for a whole style.
  let light = 0
  let dark = 0
  for (const l of basemapSource ? (layers ?? []) : []) {
    if (l?.type !== 'symbol' || String(l.id ?? '').startsWith('portolan-')) continue
    if (l.source !== basemapSource) continue
    const lum = luminanceOf(l.paint?.['text-color'])
    if (lum === null) continue
    // mid-tones vote for nobody: a tan path label is not evidence
    if (lum > 0.6) light++
    else if (lum < 0.45) dark++
  }
  if (light !== dark) return light > dark

  if ((layers ?? []).some(l => l?.type === 'raster')) return true
  return fallbackDark
}

/**
 * How to letter a station name over this style.
 *
 *   dark map  -> near-white text, dark halo
 *   light map -> near-black text, light halo
 *
 * The halo is taken from the basemap when it opposes the text, so the
 * separation matches what its own labels use. When it does not — some
 * label layers carry a dark halo meant for light ink, and inheriting it
 * put a dark shadow under dark text — ours is used instead. The rule
 * outranks the inheritance.
 */
export function labelPaintFor(
  layers: any[],
  fallbackDark = false,
  darkOverride?: boolean,
): { 'text-color': string; 'text-halo-color': any; 'text-halo-width': number } {
  // An engine that states its theme outright (Mapbox Standard's
  // lightPreset) outranks reading the style, which cannot see inside an
  // import at all.
  const dark = darkOverride ?? styleIsDark(layers, fallbackDark)
  const text = dark ? LABEL_TEXT_DARK_MAP : LABEL_TEXT_LIGHT_MAP
  // The basemap's `label_halo`: not quite opaque, so it reads as space around
  // the letters rather than as a second glyph traced behind them.
  const ownHalo = dark ? 'rgba(13,16,22,0.9)' : 'rgba(255,255,255,0.9)'

  let halo: any = ownHalo
  let width: number | undefined
  for (const l of layers ?? []) {
    if (l?.type !== 'symbol' || String(l.id ?? '').startsWith('portolan-')) continue
    const h = l.paint?.['text-halo-color']
    if (h === undefined) continue
    const lum = luminanceOf(h)
    // only inherit a halo that stands against the ink it surrounds
    if (lum !== null && lum > 0.5 === dark) continue
    halo = h
    width = l.paint?.['text-halo-width']
    if (String(l.id).includes('place')) break
  }

  return {
    'text-color': text,
    'text-halo-color': halo,
    'text-halo-width': width ?? 1.6,
  }
}


/**
 * How heavy a face reads, by name. A face that says nothing about its weight
 * scores 0, so it can never outrank one that does.
 */
const FACE_WEIGHTS: [RegExp, number][] = [
  [/black|heavy/i, 5],
  [/extra ?bold/i, 4],
  [/\bbold/i, 3],
  [/semi ?bold|demi/i, 2],
  [/medium/i, 1],
]

function faceWeight(name: string): number {
  return FACE_WEIGHTS.find(([re]) => re.test(name))?.[1] ?? 0
}

/**
 * The font to letter station names in: the heaviest UPRIGHT face the
 * basemap letters anything with.
 *
 * Heaviest, because a station name outranks every name around it — Apple
 * sets theirs bold over streets in medium, and weight is what carries that
 * without making the label bigger. Taking the FIRST face is what this used
 * to do, and on our own basemap the first symbol layer is `Oneway`, so the
 * intended SemiBold quietly came out Regular — level with the street names
 * it exists to outrank.
 *
 * Read off the style rather than named outright because a custom basemap
 * brings its own glyph endpoint, and a face it does not carry 404s and
 * draws nothing. Upright for two reasons: a station name in the italic
 * reserved for POIs reads as a shop, and the row estimate has to measure
 * this face on a canvas, where a face the browser lacks measures as
 * whatever it substitutes.
 */
export function labelFontFor(layers: any[], fallback: string[]): string[] {
  let best: string[] | undefined
  let bestRank = -1
  let italic: string[] | undefined
  for (const l of layers ?? []) {
    if (l?.type !== 'symbol' || String(l.id ?? '').startsWith('portolan-')) continue
    const f = (l.layout as any)?.['text-font']
    if (!Array.isArray(f) || !f.length) continue
    if (/italic|oblique|condensed/i.test(String(f[0]))) {
      italic ??= f as string[]
      continue
    }
    const rank = faceWeight(String(f[0]))
    if (rank > bestRank) {
      bestRank = rank
      best = f as string[]
    }
  }
  return best ?? italic ?? fallback
}


// ── route token disambiguation ─────────────────────────────────────────

/**
 * Choose which portolan token a bare GTFS route id means.
 *
 * A group pyramid prefixes every feed after the first, so `1` can be the
 * subway's own id AND the tail of an LIRR branch's `fN:1`. The id alone
 * cannot separate them, and picking the first match found makes the answer
 * depend on tile iteration order — the same route resolving differently
 * from one rescan to the next.
 *
 * `covered` is how many points sampled along the route's own path lie on
 * that token's ribbons. Real coverage decides; an exact id breaks a tie;
 * the token itself breaks what remains, so the result is a pure function of
 * the candidate set.
 *
 * Returns null when the candidates are genuinely ambiguous — more than one,
 * none with any coverage. That is "ask again once more tiles are in", not
 * "pick one and hope": guessing here is what put a commuter-rail line on
 * screen in place of the subway.
 */
export function pickRouteToken(
  candidates: Array<{ token: string; exact: boolean; covered: number }>,
): string | null {
  if (!candidates.length) return null
  if (candidates.length === 1) return candidates[0].token
  const scored = candidates.some(c => c.covered > 0)
  if (!scored) return null
  let best = candidates[0]
  for (const c of candidates.slice(1)) {
    const better =
      c.covered !== best.covered
        ? c.covered > best.covered
        : c.exact !== best.exact
          ? c.exact
          : c.token < best.token
    if (better) best = c
  }
  return best.token
}
