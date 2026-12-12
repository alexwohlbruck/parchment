import { searchAlongRoute } from '../search/search.service'
import { categoryService } from '../search/category.service'
import { ALONG_ROUTE_CATEGORIES } from '../../lib/directions/along-route-categories'
import type { Language } from '../../lib/i18n/i18n.types'
import type { CategoryResult } from '../../types/search.types'
import { routingService } from './routing.service'
import { MODE_COSTING } from './reroute.service'
import { type RerouteMode } from '../../types/reroute.types'
import { cumulativeDistances, pointAlong, projectAlong, type LatLng } from '../../lib/geo/polyline-projection'
import type { Location } from '../../types/valhalla.types'
import type { Place } from '../../types/place.types'
import {
  AlongRouteRequest,
  AlongRouteResult,
} from '../../types/route-search.types'

const BUFFER_METERS: Record<RerouteMode, number> = { walking: 250, cycling: 500, driving: 2000 }

/** How far past the place's entry point the detour rejoins the route. */
const REJOIN_AHEAD_METERS: Record<RerouteMode, number> = { walking: 100, cycling: 200, driving: 400 }

export interface AlongRouteDeps {
  search: typeof searchAlongRoute
  duration: (points: LatLng[], mode: RerouteMode) => Promise<number | null>
}

async function routeDuration(points: LatLng[], mode: RerouteMode): Promise<number | null> {
  const locations: Location[] = points.map(p => ({ type: 'coordinates', value: [p.lat, p.lng] }))
  try {
    const route = await routingService.getRoute(locations, MODE_COSTING[mode])
    return route.routes[0]?.summary.totalDuration ?? null
  } catch {
    return null
  }
}

export async function searchAlongNavRoute(
  request: AlongRouteRequest,
  deps: AlongRouteDeps = { search: searchAlongRoute, duration: routeDuration },
): Promise<AlongRouteResult[]> {
  const { route, mode } = request
  if (route.length < 2) return []
  const limit = request.limit ?? 10
  const buffer = BUFFER_METERS[mode]
  // Free-text matches are not confined to the corridor upstream, so ask for spares and trim here.
  const places = await deps.search(
    { type: 'LineString', coordinates: route.map(p => [p.lng, p.lat]) },
    { query: request.query, categories: request.categories, buffer, limit: limit * 3 },
  )
  const cumulative = cumulativeDistances(route)
  const ahead = places
    .map(place => ({ place, center: place.geometry?.value?.center }))
    .filter((r): r is { place: Place; center: LatLng } => !!r.center)
    .map(r => ({ ...r, ...projectAlong(route, r.center, cumulative) }))
    .filter(r => r.along > 0 && r.offset <= buffer)
    .slice(0, limit)
    .map(({ place, center, along }) => ({ place, center, alongDistance: along }))

  const results = await Promise.all(
    ahead.map(async ({ place, center, alongDistance }) => {
      const entry = pointAlong(route, alongDistance, cumulative)
      const rejoin = pointAlong(route, alongDistance + REJOIN_AHEAD_METERS[mode], cumulative)
      const [via, direct] = await Promise.all([
        deps.duration([entry, center, rejoin], mode),
        deps.duration([entry, rejoin], mode),
      ])
      const detourSeconds = via != null && direct != null ? Math.max(0, via - direct) : null
      return { place, alongDistance, detourSeconds }
    }),
  )
  return results.sort((a, b) => a.alongDistance - b.alongDistance)
}

/** The categories offered for searching ahead, by way of travelling, named in `language`. */
export function alongRouteCategories(language: Language): Record<RerouteMode, CategoryResult[]> {
  const resolve = (ids: string[]) =>
    ids.flatMap(id => categoryService.getCategoryById(id, language) ?? [])
  return {
    driving: resolve(ALONG_ROUTE_CATEGORIES.driving),
    cycling: resolve(ALONG_ROUTE_CATEGORIES.cycling),
    walking: resolve(ALONG_ROUTE_CATEGORIES.walking),
  }
}
