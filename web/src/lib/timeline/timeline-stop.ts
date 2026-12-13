import type { RouteLocationRaw } from 'vue-router'
import type { LocationHistoryStop } from '@server/types/location-history.types'
import { getPlaceRouteFromExternalIds } from '@/lib/place/place-route'

type FindBookmark = (id: string) => { externalIds: Record<string, string> } | undefined

/** The saved place a stay opens, or null when it should only centre the map. */
export function timelineStopRoute(
  stop: Pick<LocationHistoryStop, 'bookmarkId'>,
  findBookmark: FindBookmark,
): RouteLocationRaw | null {
  if (!stop.bookmarkId) return null
  const bookmark = findBookmark(stop.bookmarkId)
  return bookmark ? getPlaceRouteFromExternalIds(bookmark.externalIds) : null
}
