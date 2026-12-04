import type { OpeningHours } from '@/types/place.types'
import { isPlaceOpenAt, isPlaceOpenNow, isPlaceOpenUntil } from '@/lib/place/place-hours'
import { formatClockTime } from '@/lib/time-format'

export type HoursFilterMode = 'now' | 'at' | 'until'

export type HoursFilter =
  | { mode: 'now' }
  /** `day` is 0 (Sunday) to 6, or null for whatever today is. */
  | { mode: 'at' | 'until'; time: string; day: number | null }

export const WEEKDAY_LABELS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']

const TIMED = /^(at|until)@((?:[01]\d|2[0-3]):[0-5]\d)(?:@([0-6]))?$/

/** `now`, `until@22:00`, or `at@09:00@6` with a weekday. */
export function serializeHoursFilter(filter: HoursFilter): string {
  if (filter.mode === 'now') return 'now'
  const base = `${filter.mode}@${filter.time}`
  return filter.day === null ? base : `${base}@${filter.day}`
}

export function parseHoursFilter(raw: unknown): HoursFilter | null {
  if (raw === 'now') return { mode: 'now' }
  const match = typeof raw === 'string' ? TIMED.exec(raw) : null
  if (!match) return null
  return {
    mode: match[1] as 'at' | 'until',
    time: match[2],
    day: match[3] === undefined ? null : Number(match[3]),
  }
}

export function hoursFilterLabel(filter: HoursFilter): string {
  if (filter.mode === 'now') return 'Open now'
  const time = formatClockTime(filter.time, { omitZeroMinutes: true })
  if (filter.day === null) return `${filter.mode === 'at' ? 'At' : 'Until'} ${time}`
  return `${WEEKDAY_LABELS[filter.day]} ${filter.mode} ${time}`
}

/** null when the place has no schedule to check. */
export function matchesHoursFilter(
  hours: OpeningHours | null | undefined,
  filter: HoursFilter,
  timezone?: string,
): boolean | null {
  if (filter.mode === 'now') return isPlaceOpenNow(hours, timezone)
  const check = filter.mode === 'at' ? isPlaceOpenAt : isPlaceOpenUntil
  return check(hours, filter.time, filter.day, timezone)
}
