import { withElevationProfiles } from '../../server/src/lib/directions/elevation-profile'
import { TRAILS_GROUP_ID, withTrailSummaries } from '../../server/src/lib/category/trails'
import type { Rgb } from './watch-tiles'
import { recordedCategorySearch } from './fixtures/places'

const NODA_BOUNDS = { north: 35.3, south: 35.2, east: -80.7, west: -80.9 }

/**
 * Spec 31n's outdoors fixtures: the topographic raster variants as numbered tiles over a made-up pair of hills,
 * `elevationProfile` on `POST /directions { elevation: true }` and the Trails category, both through the server's
 * own code so the shapes match it.
 */

export const OUTDOORS_BACKGROUND: Record<string, string> = {
  'outdoors-light': '#eef0e2',
  'outdoors-dark': '#1d2119',
  'outdoors-light-ft': '#eef0e2',
  'outdoors-dark-ft': '#1d2119',
}

export const isOutdoors = (variant: string) => variant in OUTDOORS_BACKGROUND

type Point = { lat: number; lng: number }

/** One hill over NoDa and a taller one north of it, in metres above a 200 m plain. */
const HILLS = [
  { lat: 35.2516, lng: -80.8079, height: 120, radius: 0.012 },
  { lat: 35.268, lng: -80.79, height: 220, radius: 0.02 },
]

export function elevationAt({ lat, lng }: Point): number {
  return 200 + HILLS.reduce((sum, h) => sum + h.height * Math.exp(-((lat - h.lat) ** 2 + (lng - h.lng) ** 2) / (2 * h.radius ** 2)), 0)
}

/**
 * The interval a raster tile at `z` shows, as the real outdoors map does: Barrelman's contours are 50 m to z11,
 * 20 m at z12 and 10 m from z13, and a 256-point raster tile reads the vector zoom one below it.
 */
export function contourInterval(z: number, feet: boolean): number | null {
  const vectorZ = z - 1
  if (vectorZ < 10) return null
  const step = vectorZ >= 13 ? [10, 25] : vectorZ >= 12 ? [20, 50] : [50, 100]
  return feet ? step[1] * 0.3048 : step[0]
}

function tilePoint(z: number, x: number, y: number, fx: number, fy: number): Point {
  const n = 2 ** z
  const lng = ((x + fx) / n) * 360 - 180
  const lat = (Math.atan(Math.sinh(Math.PI * (1 - (2 * (y + fy)) / n))) * 180) / Math.PI
  return { lat, lng }
}

/** Shaded ground and contour lines, every fifth one darker as an index line. */
export function paintRelief(variant: string, z: number, x: number, y: number, px: number, set: (cx: number, cy: number, c: Rgb) => void) {
  const dark = variant.includes('dark')
  const step = contourInterval(z, variant.endsWith('-ft'))
  const heights = new Float64Array((px + 1) * (px + 1))
  for (let cy = 0; cy <= px; cy++) {
    for (let cx = 0; cx <= px; cx++) heights[cy * (px + 1) + cx] = elevationAt(tilePoint(z, x, y, cx / px, cy / px))
  }
  const ground: Rgb = dark ? [29, 33, 25] : [238, 240, 226]
  const line: Rgb = dark ? [150, 120, 80] : [170, 130, 90]
  for (let cy = 0; cy < px; cy++) {
    for (let cx = 0; cx < px; cx++) {
      const h = heights[cy * (px + 1) + cx]
      const right = heights[cy * (px + 1) + cx + 1]
      const below = heights[(cy + 1) * (px + 1) + cx]
      const shade = Math.max(-0.25, Math.min(0.25, (h - right + h - below) * 0.4))
      let color = ground.map((c) => c * (1 + shade))
      if (step) {
        const band = Math.floor(h / step)
        if (band !== Math.floor(right / step) || band !== Math.floor(below / step)) {
          const index = Math.max(band, Math.floor(right / step), Math.floor(below / step)) % 5 === 0
          color = index ? line.map((c) => c * 0.8) : line
        }
      }
      set(cx, cy, color.map((c) => Math.max(0, Math.min(255, Math.round(c)))) as Rgb)
    }
  }
}

type Segment = { mode?: string; geometry?: (Point & { elevation?: number })[] }

/** The plan with `elevationProfile` beside each trip, heights filled in from the hills where a recording lacks them. */
export function withElevation<P extends { trips: { trip: { segments: Segment[] } }[] }>(plan: P, body: { elevation?: boolean } | undefined): P {
  if (!body?.elevation) return plan
  const filled = {
    ...plan,
    trips: plan.trips.map((t) => ({
      ...t,
      trip: {
        ...t.trip,
        segments: t.trip.segments.map((s) =>
          s.mode === 'transit' || !Array.isArray(s.geometry)
            ? s
            : { ...s, geometry: s.geometry.map((p) => ({ ...p, elevation: p.elevation ?? Math.round(elevationAt(p) * 10) / 10 })) }),
      },
    })),
  }
  return withElevationProfiles(filled)
}

const point = (lat: number, lng: number) => ({ value: { type: 'point', center: { lat, lng } }, sourceId: 'osm', timestamp: '2026-12-12T00:00:00.000Z' })

/** Two routes and a trailhead near NoDa, as Barrelman would map them. */
const TRAILS = [
  { id: 'node/31n-1', name: { value: 'Little Sugar Creek Greenway Trailhead' }, geometry: point(35.2468, -80.8086), tags: { highway: 'trailhead' } },
  { id: 'relation/31n-2', name: { value: 'Cross Charlotte Trail' }, geometry: point(35.2551, -80.8015), tags: { type: 'route', route: 'hiking', distance: '12.8', ascent: '140' } },
  { id: 'relation/31n-3', name: { value: 'Reedy Creek Loop' }, geometry: point(35.2832, -80.7322), tags: { type: 'route', route: 'foot', distance: '6.5' } },
]

/** `POST /search/category` for `group/trails`, null for any other preset. */
export function trailsCategory(body: { presetId: string; maxResults?: number }) {
  if (body.presetId !== TRAILS_GROUP_ID) return null
  const template = recordedCategorySearch({ presetId: 'group/coffee_shop', bounds: NODA_BOUNDS }).results[0]
  const places = TRAILS.slice(0, body.maxResults ?? 30).map((t) => ({
    ...template,
    ...t,
    externalIds: { osm: t.id },
    name: { ...template.name, value: t.name.value },
    geometry: { ...template.geometry, value: t.geometry.value },
    description: null,
    placeType: { ...template.placeType, value: t.tags.highway === 'trailhead' ? 'Trailhead' : 'Hiking route' },
    icon: { category: 'park', icon: 'Mountain', iconPack: 'lucide', presetId: t.tags.highway === 'trailhead' ? 'highway/trailhead' : `type/route/${t.tags.route}` },
    contactInfo: { phone: null, email: null, website: null, socials: {} },
    amenities: {},
    summary: undefined,
    photos: [],
    address: null,
    openingHours: null,
  }))
  const results = withTrailSummaries(places as never[])
  return { presetId: body.presetId, results, fieldDefinitions: [], hasMore: false, executedAt: new Date().toISOString() }
}
