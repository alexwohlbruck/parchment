import dayjs from 'dayjs'
import customParseFormat from 'dayjs/plugin/customParseFormat'
import type { TransitDeparture } from '@/types/place.types'

dayjs.extend(customParseFormat)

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
