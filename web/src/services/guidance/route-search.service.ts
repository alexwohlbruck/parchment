import { api } from '@/lib/api'
import type { LngLat } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import type { AlongRouteCategories } from '@server/types/route-search.types'
import { isServerRouteMode, serverRouteMode } from '@/lib/directions/travel-mode'

export interface AheadResult {
  place: Place
  /** Metres ahead along the route. */
  alongDistance: number
  /** Extra seconds stopping there adds, when it could be routed. */
  detourSeconds: number | null
}

export function canSearchAhead(mode: string): boolean {
  return isServerRouteMode(mode)
}

export async function searchAhead(params: {
  route: LngLat[]
  mode: string
  query?: string
  categories?: string[]
  signal?: AbortSignal
}): Promise<AheadResult[]> {
  const { data } = await api.post(
    '/search/along-route',
    {
      route: params.route.map(p => ({ lat: p.lat, lng: p.lng })),
      mode: serverRouteMode(params.mode),
      query: params.query || undefined,
      categories: params.categories,
    },
    { signal: params.signal },
  )
  return data?.results ?? []
}

const categoriesByLanguage = new Map<string, Promise<AlongRouteCategories>>()

/** The categories offered for searching ahead, by travel mode; fetched once per language. */
export function fetchAlongRouteCategories(language: string): Promise<AlongRouteCategories> {
  let request = categoriesByLanguage.get(language)
  if (!request) {
    request = api.get<AlongRouteCategories>('/search/along-route/categories').then(r => r.data)
    request.catch(() => categoriesByLanguage.delete(language))
    categoriesByLanguage.set(language, request)
  }
  return request
}
