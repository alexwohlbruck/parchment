import type { RouteDetail } from '@/types/transit.types'
import { getRouteTypeKey } from '@/lib/transit/route-type'
import type { RecentPlaceEntry } from './recent-entries'

const ROUTE_MODE_ICONS: Record<string, string> = { bus: 'Bus', ferry: 'Ship' }

/**
 * A transit line as a recent place. Its id is the search hit's
 * `transit-route/<feedId>:<routeId>`, so it dedupes with that hit and routes
 * back to the line through `getPlaceRoute`.
 */
export function transitRouteToRecentPlace(route: RouteDetail): RecentPlaceEntry {
  const shortName = route.routeShortName?.trim()
  return {
    id: `transit-route/${route.feedId}:${route.routeId}`,
    title: route.routeLongName?.trim() || shortName || route.routeId,
    subtitle: route.agencyName || undefined,
    icon: ROUTE_MODE_ICONS[getRouteTypeKey(route.routeType ?? undefined)] ?? 'TrainFront',
    bullet: shortName
      ? { label: shortName, color: route.routeColor, textColor: route.routeTextColor }
      : undefined,
    at: Date.now(),
  }
}
