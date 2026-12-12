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

export const routes: Route[] = [
  get('/places/details', ({ query }) => (query.get('source') === 'osm' && recordedPlace(query.get('id') ?? '')) || PASS),
  get('/places/widgets/related_places', relatedPlaces),
  get('/search', search),
  post('/search/category', ({ body }) => recordedCategorySearch(body)),
  post('/directions', ({ body }) => recordedTrips(body?.selectedMode ?? 'multi')),
  post('/directions/estimates', estimates),
  post('/directions/snapshots', () => ({ id: crypto.randomUUID().slice(0, 10) })),
]
