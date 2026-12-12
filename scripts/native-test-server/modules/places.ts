import { get, PASS, post, type Context, type Route } from '../router'
import { recordedCategorySearch, recordedPlace, recordedRelated, recordedSearch, recordedTrips } from '../fixtures/places'
import { proxy } from '../upstream'
import { convertToAutocompleteResult } from '../../../server/src/lib/search/search-result'
import type { SearchResult } from '../../../server/src/types/search.types'

const isTimeZone = (parent: { name?: string }) => /\btime ?zone\b/i.test(parent.name ?? '')

/** "Located in" from production, minus the time-zone areas OSM files places under. */
async function relatedPlaces(ctx: Context) {
  const osmId = ctx.query.get('osmId') ?? ''
  const recorded = recordedRelated(osmId, ctx.query.get('strategy') ?? '')
  if (recorded) return recorded
  const res = await proxy(ctx.req, ctx.url)
  if (!res.ok) return res
  const data = await res.json()
  const value = data?.data?.value
  if (Array.isArray(value?.parents)) value.parents = value.parents.filter((parent: { name?: string }) => !isTimeZone(parent))
  return data
}

/** The recorded search, slimmed to the autocomplete shape when asked, as the server does. */
function search({ query }: Context) {
  const recorded = recordedSearch(query.get('q') ?? '') as { results: SearchResult[] } | null
  if (!recorded) return PASS
  if (query.get('autocomplete') !== 'true') return recorded
  return { ...recorded, results: recorded.results.map(convertToAutocompleteResult) }
}

function estimates(ctx: Context) {
  const seconds: Record<string, number> = {}
  for (const mode of (ctx.body?.modes ?? []) as string[]) {
    const recordedMode = mode === 'cycling' ? 'biking' : mode
    seconds[mode] = recordedTrips(recordedMode).trips[0]?.trip.tripStats.totalDuration ?? 900
  }
  return { estimates: seconds }
}

type Point = { lat: number; lng: number }

const EARTH_M = 6_371_000

function metresBetween(a: Point, b: Point) {
  const rad = Math.PI / 180
  const x = (b.lng - a.lng) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  const y = (b.lat - a.lat) * rad
  return Math.hypot(x, y) * EARTH_M
}

/** A reroute straight back to the segment's end, so a watch or phone walking off the route sees a fresh one at once. */
function reroute({ body }: Context) {
  const from: Point = body?.position
  const to: Point = body?.destination
  const mode = body?.mode === 'cycling' || body?.mode === 'driving' ? body.mode : 'walking'
  const distance = metresBetween(from, to)
  const steps = Math.max(1, Math.round(distance / 20))
  const geometry = Array.from({ length: steps + 1 }, (_, i) => ({ lat: from.lat + ((to.lat - from.lat) * i) / steps, lng: from.lng + ((to.lng - from.lng) * i) / steps }))
  const duration = distance / (mode === 'walking' ? 1.4 : mode === 'cycling' ? 5 : 12)
  return {
    segment: {
      mode,
      geometry,
      duration,
      distance,
      instructions: [
        { type: 'start', text: 'Head back to the route', coordinate: from, distance, duration },
        { type: 'destination', text: 'Arrive', coordinate: to, distance: 0, duration: 0 },
      ],
    },
  }
}

export const routes: Route[] = [
  get('/places/details', ({ query }) => (query.get('source') === 'osm' && recordedPlace(query.get('id') ?? '')) || PASS),
  get('/places/widgets/related_places', relatedPlaces),
  get('/search', search),
  post('/search/category', ({ body }) => recordedCategorySearch(body)),
  post('/directions', ({ body }) => recordedTrips(body?.selectedMode ?? 'multi')),
  post('/directions/estimates', estimates),
  post('/directions/reroute', reroute),
  post('/directions/snapshots', () => ({ id: crypto.randomUUID().slice(0, 10) })),
]
