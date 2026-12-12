import { encodePng, MANIFEST } from './watch-tiles'

/**
 * Spec 31n's client-facing shapes, as a stand-in until `feature/31n-server` lands: the outdoors raster variants (drawn
 * here as synthetic contours over a made-up hill), `elevationProfile` on `POST /directions/ { elevation: true }`, and a
 * Trails category. Reconcile with the real server's shapes when they merge.
 */

export const OUTDOORS_VARIANTS = ['outdoors-light', 'outdoors-dark', 'outdoors-light-ft', 'outdoors-dark-ft']

export const OUTDOORS_MANIFEST = {
  ...MANIFEST,
  variants: [...MANIFEST.variants, ...OUTDOORS_VARIANTS],
  background: {
    ...MANIFEST.background,
    'outdoors-light': '#eef0e2',
    'outdoors-dark': '#1d2119',
    'outdoors-light-ft': '#eef0e2',
    'outdoors-dark-ft': '#1d2119',
  },
  attribution: `${MANIFEST.attribution} · Mapterhorn DEM · Contours`,
}

type Point = { lat: number; lng: number }

/** Hills for the contours: one over NoDa and one north of it, metres above a 200 m plain. */
const HILLS = [
  { lat: 35.2516, lng: -80.8079, height: 120, radius: 0.012 },
  { lat: 35.268, lng: -80.79, height: 220, radius: 0.02 },
]

export function elevationAt({ lat, lng }: Point): number {
  return 200 + HILLS.reduce((sum, h) => sum + h.height * Math.exp(-((lat - h.lat) ** 2 + (lng - h.lng) ** 2) / (2 * h.radius ** 2)), 0)
}

/** Where contours exist: which regions get them is still undecided, so outside this box only hillshade is drawn. */
export const CONTOUR_COVERAGE = { west: -81.0, south: 35.15, east: -80.7, north: 35.35 }

function covered({ lat, lng }: Point): boolean {
  const c = CONTOUR_COVERAGE
  return lat >= c.south && lat <= c.north && lng >= c.west && lng <= c.east
}

/** 10, 20 or 50 m by zoom; 25, 50 or 100 ft for the `-ft` copies. */
function interval(z: number, feet: boolean): number {
  const metres = z >= 15 ? 10 : z >= 13 ? 20 : 50
  return feet ? (metres === 10 ? 25 : metres === 20 ? 50 : 100) * 0.3048 : metres
}

function tileLatLng(z: number, x: number, y: number, fx: number, fy: number): Point {
  const n = 2 ** z
  const lng = ((x + fx) / n) * 360 - 180
  const lat = (Math.atan(Math.sinh(Math.PI * (1 - (2 * (y + fy)) / n))) * 180) / Math.PI
  return { lat, lng }
}

/** Contours (every fifth an index line) over shaded relief inside the coverage, shaded relief alone outside it. */
export function outdoorsTile(variant: string, z: number, x: number, y: number, scale: number): Uint8Array<ArrayBuffer> {
  const px = 256 * scale
  const dark = variant.includes('dark')
  const step = interval(z, variant.endsWith('-ft'))
  const heights = new Float64Array((px + 1) * (px + 1))
  for (let cy = 0; cy <= px; cy++) {
    for (let cx = 0; cx <= px; cx++) heights[cy * (px + 1) + cx] = elevationAt(tileLatLng(z, x, y, cx / px, cy / px))
  }
  const ground = dark ? [29, 33, 25] : [238, 240, 226]
  const line = dark ? [150, 120, 80] : [170, 130, 90]
  const pixels = new Uint8Array(px * px * 3)
  for (let cy = 0; cy < px; cy++) {
    for (let cx = 0; cx < px; cx++) {
      const h = heights[cy * (px + 1) + cx]
      const right = heights[cy * (px + 1) + cx + 1]
      const below = heights[(cy + 1) * (px + 1) + cx]
      const shade = Math.max(-0.25, Math.min(0.25, (h - right + h - below) * 0.4))
      let color = ground.map((c) => c * (1 + shade))
      const band = Math.floor(h / step)
      const inside = covered(tileLatLng(z, x, y, cx / px, cy / px))
      if (inside && (band !== Math.floor(right / step) || band !== Math.floor(below / step))) {
        const index = Math.max(band, Math.floor(right / step), Math.floor(below / step)) % 5 === 0
        color = index ? line.map((c) => c * 0.8) : line
      }
      pixels.set(color.map((c) => Math.max(0, Math.min(255, Math.round(c)))), (cy * px + cx) * 3)
    }
  }
  return encodePng(px, px, pixels)
}

const MAX_SAMPLES = 200
const NOISE_M = 3

function metres(a: Point, b: Point): number {
  const x = ((b.lng - a.lng) * Math.PI) / 180 * Math.cos(((a.lat + b.lat) / 2) * (Math.PI / 180))
  const yy = ((b.lat - a.lat) * Math.PI) / 180
  return Math.hypot(x, yy) * 6_371_000
}

/** `{ distances, elevations, ascent, descent }` from a trip's geometry, at most 200 samples. */
export function elevationProfile(points: (Point & { elevation?: number })[]) {
  const withHeight = points.map((p) => ({ ...p, elevation: p.elevation ?? elevationAt(p) }))
  if (withHeight.length < 2) return undefined
  const along = [0]
  for (let i = 1; i < withHeight.length; i++) along.push(along[i - 1] + metres(withHeight[i - 1], withHeight[i]))
  const length = along[along.length - 1]
  const count = Math.min(withHeight.length, MAX_SAMPLES)
  const distances = Array.from({ length: count }, (_, i) => (length * i) / (count - 1))
  const elevations = distances.map((d) => {
    const upper = Math.max(1, along.findIndex((a) => a >= d))
    const span = along[upper] - along[upper - 1]
    const f = span > 0 ? (d - along[upper - 1]) / span : 0
    return withHeight[upper - 1].elevation + (withHeight[upper].elevation - withHeight[upper - 1].elevation) * f
  })
  let anchor = withHeight[0].elevation
  let ascent = 0
  let descent = 0
  for (const { elevation } of withHeight) {
    const change = elevation - anchor
    if (Math.abs(change) < NOISE_M) continue
    if (change > 0) ascent += change
    else descent -= change
    anchor = elevation
  }
  return { distances, elevations, ascent: Math.round(ascent), descent: Math.round(descent) }
}

/** Adds `elevationProfile` to each trip when the request asks for it. */
export function withElevation<T extends { trips: { trip: { segments: any[] } }[] }>(plan: T, body: { elevation?: boolean } | undefined): T {
  if (!body?.elevation) return plan
  return {
    ...plan,
    trips: plan.trips.map((t) => {
      const points = t.trip.segments.flatMap((s) => (Array.isArray(s.geometry) ? s.geometry : []))
      return { ...t, elevationProfile: elevationProfile(points) }
    }),
  }
}

export const TRAILS_PRESET = 'group/trails'

const TRAILS = [
  { id: 'node/31n-1', name: 'Little Sugar Creek Greenway Trailhead', lat: 35.2468, lng: -80.8086, length: 4200, ascent: 35 },
  { id: 'relation/31n-2', name: 'Cross Charlotte Trail', lat: 35.2551, lng: -80.8015, length: 12_800, ascent: 140 },
  { id: 'node/31n-3', name: 'Reedy Creek Trailhead', lat: 35.2832, lng: -80.7322, length: 6500, ascent: 90 },
]

/** Category search for Trails, in the recorded places' shape with a `trail` value. */
export function trailsCategory(body: { presetId: string; maxResults?: number }) {
  const results = TRAILS.slice(0, body.maxResults ?? 30).map((t) => ({
    id: t.id,
    name: { value: t.name },
    geometry: { value: { type: 'Point', center: { lat: t.lat, lng: t.lng } } },
    trail: { value: { length: t.length, ascent: t.ascent } },
  }))
  return { presetId: body.presetId, results, fieldDefinitions: [], hasMore: false, executedAt: new Date().toISOString() }
}
