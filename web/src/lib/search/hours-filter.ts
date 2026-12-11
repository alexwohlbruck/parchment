import type { OpeningHours } from '@/types/place.types'
import { isPlaceOpenAt, isPlaceOpenNow, isPlaceOpenUntil } from '@/lib/place/place-hours'
import { formatClockTime } from '@/lib/time-format'
import type { Translate } from '@/lib/i18n/translate.types'

export type HoursFilterMode = 'now' | 'at' | 'until'

export type HoursFilter =
  | { mode: 'now' }
  /** `day` is 0 (Sunday) to 6, or null for whatever today is. */
  | { mode: 'at' | 'until'; time: string; day: number | null }

/** 1 January 2023 was a Sunday. */
const SUNDAY = Date.UTC(2023, 0, 1)

/** The locale's short name for `day`, 0 (Sunday) to 6. */
export function weekdayLabel(day: number, locale: string): string {
  return new Intl.DateTimeFormat(locale, { weekday: 'short', timeZone: 'UTC' }).format(SUNDAY + day * 86_400_000)
}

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

export function hoursFilterLabel(filter: HoursFilter, t: Translate, locale: string): string {
  if (filter.mode === 'now') return t('search.hours.openNow')
  const time = formatClockTime(filter.time, { omitZeroMinutes: true })
  if (filter.day === null) return t(`search.hours.${filter.mode}`, { time })
  const key = filter.mode === 'at' ? 'dayAt' : 'dayUntil'
  return t(`search.hours.${key}`, { day: weekdayLabel(filter.day, locale), time })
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
