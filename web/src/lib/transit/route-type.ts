import { capitalize } from '@/lib/string'
import type { TransitRouteType } from '@/types/trip.types'

const KEY_BY_PLANNER_TYPE: Record<TransitRouteType, string> = {
  tram: 'tram',
  subway: 'subway',
  rail: 'rail',
  bus: 'bus',
  ferry: 'ferry',
  cable_tram: 'tram',
  aerial_lift: 'tram',
  funicular: 'tram',
  trolleybus: 'bus',
  monorail: 'rail',
}

/** GTFS route_type number, basic or extended → the trip planner's name for it. */
export function gtfsRouteType(type: number): TransitRouteType {
  if (type === 0 || (type >= 900 && type < 1000)) return 'tram'
  if (type === 1 || (type >= 400 && type < 500)) return 'subway'
  if (type === 2 || (type >= 100 && type < 200)) return 'rail'
  if (type === 4 || type === 1000 || type === 1200) return 'ferry'
  if (type === 5) return 'cable_tram'
  if (type === 6 || (type >= 1300 && type < 1400)) return 'aerial_lift'
  if (type === 7 || type === 1400) return 'funicular'
  if (type === 11 || type === 800) return 'trolleybus'
  if (type === 12 || type === 405) return 'monorail'
  return 'bus'
}

/** GTFS route_type number, or the trip planner's name for it → the i18n key naming that mode. */
export function getRouteTypeKey(type?: number | TransitRouteType | null): string {
  if (typeof type === 'string') return KEY_BY_PLANNER_TYPE[type] ?? 'vehicle'
  if (type == null) return 'vehicle'
  // Extended (1000+) types share a leading digit range with their basic
  // equivalent; only the handful of families we actually name are mapped.
  if (type === 0 || type === 900) return 'tram'
  if (type === 1 || (type >= 400 && type <= 405)) return 'subway'
  if (type === 2 || type === 12 || (type >= 100 && type <= 117)) return 'rail'
  if (type === 4 || type === 1000 || type === 1200) return 'ferry'
  if (type === 3 || type === 11 || (type >= 700 && type <= 800)) return 'bus'
  if (type === 5 || type === 6 || type === 7) return 'tram'
  return 'vehicle'
}

/** Longest a route name can be before it stops working as a bullet. */
const MAX_BULLET_LABEL = 6

/**
 * What to print on a route bullet.
 *
 * `route_short_name` is what a bullet is for — "6", "N", "M15". Plenty of feeds
 * publish none (the Roosevelt Island Tramway is one), and falling through to the
 * route id put a raw "10092" on the station header where a rider expects a line.
 * A long name goes on the bullet only if it is genuinely bullet-sized; otherwise
 * the mode carries it, which is what the other map apps show there too.
 */
export function getRouteBulletLabel(
  route: { shortName?: string | null; longName?: string | null; type?: number },
  t: (key: string, choice?: number) => string,
): string {
  const short = route.shortName?.trim()
  if (short) return short

  const long = route.longName?.trim()
  if (long && long.length <= MAX_BULLET_LABEL) return long

  // `vehicleType` entries are pluralised ("tram | trams") — take the singular.
  const mode = t(`place.transit.vehicleType.${getRouteTypeKey(route.type)}`, 1)
  return capitalize(mode)
}
