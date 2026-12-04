export type TimelineRangeMode = 'day' | 'range'

export interface TimelineRange {
  start: Date
  end: Date
  mode: TimelineRangeMode
}

/** Days of context the chart shows around the selected day. */
const CHART_DAYS_BEFORE = 14
const CHART_DAYS_AFTER = 14

function startOfLocalDay(d: Date): Date {
  const out = new Date(d)
  out.setHours(0, 0, 0, 0)
  return out
}

function endOfLocalDay(d: Date): Date {
  const out = new Date(d)
  out.setHours(23, 59, 59, 999)
  return out
}

function addDays(d: Date, n: number): Date {
  const out = new Date(d)
  out.setDate(out.getDate() + n)
  return out
}

export function dayRange(d: Date): TimelineRange {
  return { start: startOfLocalDay(d), end: endOfLocalDay(d), mode: 'day' }
}

/**
 * Window the daily-distance chart covers. Always at least
 * `CHART_DAYS_BEFORE + CHART_DAYS_AFTER + 1` days centered on the entries
 * range — keeps surrounding-day context visible even when the user is
 * viewing a single day.
 */
export function statsRangeFor(range: TimelineRange): { start: Date; end: Date } {
  const minSpanMs =
    (CHART_DAYS_BEFORE + CHART_DAYS_AFTER + 1) * 24 * 3600 * 1000
  const span = range.end.getTime() - range.start.getTime()
  if (span >= minSpanMs) return range
  const midMs = range.start.getTime() + span / 2
  const center = startOfLocalDay(new Date(midMs))
  return {
    start: addDays(center, -CHART_DAYS_BEFORE),
    end: endOfLocalDay(addDays(center, CHART_DAYS_AFTER)),
  }
}

export const cacheKey = (range: TimelineRange) =>
  `${range.start.toISOString()}|${range.end.toISOString()}`
