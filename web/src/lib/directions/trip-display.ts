/**
 * Pure formatting and rail-paint rules for the trip timeline.
 *
 * Kept out of the view so each rule can be read — and tested — on its own.
 */

import type { Translate } from '@/lib/i18n/translate.types'

const TRIP_MODE_COLORS = {
  walking: 'bg-cobalt-500',
  driving: 'bg-violet-500',
  cycling: 'bg-forest-500',
  biking: 'bg-forest-500',
  transit: 'bg-parchment-500',
  truck: 'bg-compass-500',
} as const

const DEFAULT_MODE_COLOR = 'bg-parchment-500'
const EMPTY_RAIL_COLOR = 'bg-border'

export function modeColor(mode: string): string {
  return (
    TRIP_MODE_COLORS[mode as keyof typeof TRIP_MODE_COLORS] ?? DEFAULT_MODE_COLOR
  )
}

/** Clock time without the am/pm marker, which the surrounding row implies. */
export function formatClockCompact(date: Date): string {
  return new Intl.DateTimeFormat([], { hour: 'numeric', minute: '2-digit' })
    .formatToParts(date)
    .filter(p => p.type !== 'dayPeriod')
    .map(p => p.value)
    .join('')
    .trim()
}

/** Clock time with its am/pm marker — "3:48 PM". */
export function formatClock(date: Date): string {
  return date.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })
}

/**
 * "3:30 – 3:48 PM" for a trip's departure and arrival. The am/pm marker is
 * dropped from the start only when both ends share it, so a trip over noon
 * or midnight still reads unambiguously.
 */
export function formatTimeRange(start: Date, end: Date): string {
  const samePeriod = start.getHours() < 12 === end.getHours() < 12
  return `${samePeriod ? formatClockCompact(start) : formatClock(start)} – ${formatClock(end)}`
}

/**
 * Lead line and clock sub-line for a departure chip. Departure is detected by
 * the sign of the delta, not the rounded minute, so the last thirty seconds
 * before a run leaves never reads as "now".
 */
export function depCountdown(
  ms: number,
  nowMs: number,
  t: Translate,
): { lead: string; sub: string; now: boolean } {
  const sub = formatClockCompact(new Date(ms))
  const deltaMs = ms - nowMs

  if (deltaMs < 0) {
    const ago = Math.max(1, Math.round(-deltaMs / 60_000))
    const lead = ago < 60 ? t('general.timeAgo.minutesAgo', { n: ago }) : t('directions.departure.departed')
    return { lead, sub, now: false }
  }

  const min = Math.round(deltaMs / 60_000)
  if (min === 0) return { lead: t('directions.departure.now'), sub, now: true }
  if (min < 60) return { lead: t('directions.departure.minutes', { n: min }), sub, now: false }

  const h = Math.floor(min / 60)
  const m = min % 60
  const lead = m ? t('directions.departure.hoursMinutes', { h, m }) : t('directions.departure.hours', { h })
  return { lead, sub, now: false }
}

export function joinStatus(base: string, extra: string | null): string {
  return extra ? `${base} — ${extra}` : base
}

export function movingDuration(segment: {
  duration?: number
  waitSeconds?: number
}): number {
  return Math.max(0, (segment.duration || 0) - (segment.waitSeconds ?? 0))
}

/** Waits under a minute are timetable noise rather than something to show. */
export function waitMinutes(segment: { waitSeconds?: number }): number {
  const w = segment.waitSeconds ?? 0
  return w >= 60 ? Math.round(w / 60) : 0
}

/**
 * "Enter at <place>": OSM name or ref, else the corner. A direction description
 * helps entering and is noise exiting. Empty when nothing names the entrance.
 */
export function entrancePhrase(
  entrance:
    | {
        role?: string
        name?: string | null
        ref?: string | null
        cornerLabel?: string | null
        description?: string | null
      }
    | null
    | undefined,
  t: Translate,
): string {
  if (!entrance) return ''
  const exit = entrance.role === 'exit'
  const place = entrance.name || entrance.ref || entrance.cornerLabel
  if (place) return t(exit ? 'directions.entrance.exitAt' : 'directions.entrance.enterAt', { place })
  if (!exit && entrance.description) {
    return t('directions.entrance.enterToward', { description: entrance.description })
  }
  return ''
}

/** The direction as signed ("Uptown & The Bronx") with its terminal second, else the headsign alone. */
export function rideDirection(segment: {
  directionLabel?: string
  headsign?: string
  lineLongName?: string
}): { label?: string; toward?: string } {
  const { directionLabel, headsign } = segment
  if (!directionLabel) return { label: headsign || segment.lineLongName }
  return {
    label: directionLabel,
    toward: headsign && headsign.toLowerCase() !== directionLabel.toLowerCase() ? headsign : undefined,
  }
}

/** Paint for the rail inside a transit card: the line's own colour, full strength. */
export function segmentRail(segment: {
  mode?: string
  lineColor?: string | null
}): { class?: string; style?: Record<string, string> } {
  if (segment.lineColor) {
    return { style: { background: `#${segment.lineColor}` } }
  }
  return { class: modeColor(segment.mode ?? '') }
}

type RailEntry =
  | { kind: 'segment'; segment: { mode?: string; lineColor?: string | null } }
  | { kind: string }

/** The rail takes its colour from the nearest segment in the given direction. */
export function railColorAt(
  entries: RailEntry[],
  entryIndex: number,
  position: 'above' | 'below',
): string {
  const step = position === 'above' ? -1 : 1
  for (let j = entryIndex + step; j >= 0 && j < entries.length; j += step) {
    const e = entries[j]
    if (e.kind === 'segment') {
      return modeColor((e as { segment: { mode?: string } }).segment.mode ?? '')
    }
  }
  return EMPTY_RAIL_COLOR
}

export function railStyleAt(
  entries: RailEntry[],
  entryIndex: number,
  position: 'above' | 'below',
): Record<string, string> {
  const step = position === 'above' ? -1 : 1
  for (let j = entryIndex + step; j >= 0 && j < entries.length; j += step) {
    const e = entries[j]
    if (e.kind !== 'segment') continue
    const { lineColor } = (e as { segment: { lineColor?: string | null } }).segment
    return lineColor ? { background: `#${lineColor}` } : {}
  }
  return {}
}

/** Suggestions are shown in the planner's ranking, best first. */
export function byRank<T extends { rank: number }>(trips: readonly T[]): T[] {
  return [...trips].sort((a, b) => a.rank - b.rank)
}

export function formatCurrency(cost: { currency: string; amount: number }): string {
  return new Intl.NumberFormat('en-US', { style: 'currency', currency: cost.currency }).format(cost.amount)
}

interface RentalPricing {
  currency: string
  estimatedCost: number
  unlockPrice: number
  perMinuteRate: number
}

/** "≈ $12.12" — estimated single-ride fare. */
export function formatRentalFare(p: RentalPricing, t: Translate): string {
  return t('directions.fare.estimate', { price: formatCurrency({ currency: p.currency, amount: p.estimatedCost }) })
}

/** "$4.99 unlock + $0.41/min" — the rate card behind the estimate. */
export function formatFareBreakdown(p: RentalPricing, t: Translate): string {
  const unlock = t('directions.fare.unlock', { price: formatCurrency({ currency: p.currency, amount: p.unlockPrice }) })
  if (p.perMinuteRate <= 0) return unlock
  return t('directions.fare.perMinute', { unlock, price: formatCurrency({ currency: p.currency, amount: p.perMinuteRate }) })
}
