import dayjs from 'dayjs'
import { capitalize } from '@/lib/string'
import customParseFormat from 'dayjs/plugin/customParseFormat'
import type { TransitDeparture } from '@/types/place.types'

dayjs.extend(customParseFormat)

export type TFn = (key: string) => string

/**
 * Wall-clock time of a departure (HH:mm), preferring the server-computed
 * absolute timestamp (service_date + time + timezone) over the bare
 * HH:mm:ss field, which can't be disambiguated as today vs tomorrow vs
 * GTFS late-night service hours.
 */
export function formatDepartureTime(dep: TransitDeparture): string {
  const absolute = dep.departureAt || dep.arrivalAt
  if (absolute) {
    const t = dayjs(absolute)
    if (t.isValid()) return t.format('HH:mm')
  }
  const timeString = dep.departureTime || dep.arrivalTime
  if (!timeString) return '--'
  const time = dayjs(timeString, 'HH:mm:ss')
  return time.isValid() ? time.format('HH:mm') : '--'
}

/**
 * Minutes from `now` until the departure. Negative for past, positive for
 * future, null for unknown. Prefers absolute timestamps. Falls back to the
 * legacy "today, bumped to tomorrow if past" interpretation when the
 * adapter only supplies bare HH:mm:ss (older feeds).
 */
export function getMinutesUntil(
  dep: TransitDeparture,
  now: Date | dayjs.Dayjs,
): number | null {
  const absolute = dep.departureAt || dep.arrivalAt
  if (absolute) {
    const t = dayjs(absolute)
    if (t.isValid()) return t.diff(dayjs(now), 'minute')
  }
  const timeString = dep.departureTime || dep.arrivalTime
  if (!timeString) return null
  const nowD = dayjs(now)
  const time = dayjs(timeString, 'HH:mm:ss')
  if (!time.isValid()) return null
  let datetime = nowD.hour(time.hour()).minute(time.minute()).second(time.second())
  let diff = datetime.diff(nowD, 'minute')
  if (diff < 0) {
    datetime = datetime.add(1, 'day')
    diff = datetime.diff(nowD, 'minute')
  }
  return diff
}

/** GTFS route_type → the i18n key naming that mode. */
export function getRouteTypeKey(routeType?: number): string {
  // Extended (1000+) types share a leading digit range with their basic
  // equivalent; only the handful of families we actually name are mapped.
  if (routeType === 0 || routeType === 900) return 'tram'
  if (routeType === 1 || (routeType! >= 400 && routeType! <= 405)) return 'subway'
  if (routeType === 2 || (routeType! >= 100 && routeType! <= 117)) return 'rail'
  if (routeType === 4 || routeType === 1000 || routeType === 1200) return 'ferry'
  if (routeType === 3 || (routeType! >= 700 && routeType! <= 800)) return 'bus'
  if (routeType === 5 || routeType === 6 || routeType === 7) return 'tram'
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
