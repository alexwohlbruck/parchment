import type { ServiceAlert } from '@/types/transit.types'
import type { DepCard, DepartureOption } from '@/lib/transit/departure-board.types'
import type { DepartureReachability } from '@/lib/transit/transit-reachability'
import { DELAY_NOTICE_SEC } from '@/lib/transit/transit-departures'
import { splitFeedId } from '@/lib/transit/transit-alerts'
import {
  depCountdown,
  formatClock,
  formatClockCompact,
  joinStatus,
} from '@/lib/directions/trip-display'

// How far back to fetch + keep already-departed runs, so the board carries
// recent past departures (shown struck) as context and they survive a rebook.
export const DEPARTURE_PAST_WINDOW_MS = 30 * 60_000

const asMs = (v: string | Date): number => new Date(v).getTime()

/** The first leg of a trip that boards transit at a known stop, or -1. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export const boardingIndex = (segs: any[]) => segs.findIndex((s) => s.mode === 'transit' && s.departureStop?.location)

/** Is this run the one the trip currently boards? */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function isCurrentDeparture(segment: any, ms: number): boolean {
  return Math.abs(ms - asMs(segment.startTime)) < 30_000
}

/** A run's line in the leg's own colours, which carry any curation the feed's lack. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function runRoute(seg: any, shortName: string): DepartureOption['route'] {
  const line = seg.routeOptions?.find((o: { shortName?: string }) => o.shortName === shortName)
    ?? { color: seg.lineColor, textColor: seg.lineTextColor }
  return { shortName, color: line.color ?? undefined, textColor: line.textColor ?? undefined }
}

/**
 * Earliest run the rider could physically board: mid-trip you can only board
 * out of the existing platform wait (arrival on foot); for the first boarding,
 * leaving home earlier is bounded by the requested departure time (or now).
 */
export function boardingFloorMs(
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  segs: any[],
  idx: number,
  tripStartMs: number,
  requestedMs: number,
): number {
  const startMs = asMs(segs[idx].startTime)
  const hasEarlierTransit = segs
    .slice(0, idx)
    .some((s) => s.mode === 'transit')
  if (hasEarlierTransit) {
    const prev = segs[idx - 1]
    return prev?.mode === 'walking'
      ? new Date(prev.endTime).getTime() - (prev.waitSeconds ?? 0) * 1000
      : startMs
  }
  return requestedMs + (startMs - tripStartMs)
}

/** The fetched departures that are this leg's line, heading the same way. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function departurePool(all: any[], seg: any): any[] {
  // Merged "4 or 5" legs match any of their interchangeable routes.
  const routeNames: (string | undefined)[] = seg.routeOptions?.length
    ? seg.routeOptions.map((o: { shortName?: string }) => o.shortName)
    : [seg.lineName]
  // Cancelled runs stay in the pool — a train vanishing off the board
  // with no explanation is worse than one struck through as cancelled.
  const sameLine = all.filter((d) => routeNames.includes(d.route?.shortName))
  // Same direction: by GTFS direction_id when present (reliable across
  // the 4 and 5, which carry different headsigns), else by headsign.
  if (seg.directionId != null) {
    const sameDir = sameLine.filter(
      (d) => String(d.directionId) === String(seg.directionId),
    )
    return sameDir.length ? sameDir : sameLine
  }
  const sameDir = sameLine.filter(
    (d) => d.headsign?.toLowerCase() === seg.headsign?.toLowerCase(),
  )
  return sameDir.length >= 2 ? sameDir : sameLine
}

/**
 * The pool as one run per departure minute, soonest first. A run is "live"
 * when any source row carries a GTFS-RT prediction for it, and keeps its route
 * so a merged board can show which train each run is.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function boardRuns(pool: any[], seg: any, fromMs: number): DepartureOption[] {
  const byMs = new Map<
    number,
    {
      realTime: boolean
      delaySec?: number
      scheduledMs?: number
      cancelled: boolean
      route?: DepartureOption['route']
      tripId?: string
    }
  >()
  for (const d of pool) {
    const depMs = new Date(d.departureTime).getTime()
    // Keep already-departed runs (down to the past window) — they show as
    // departed and give the rider useful "just missed it" context.
    if (depMs < fromMs) continue
    const prev = byMs.get(depMs)
    const schedMs = d.scheduledDepartureTime
      ? new Date(d.scheduledDepartureTime).getTime()
      : undefined
    byMs.set(depMs, {
      realTime: (prev?.realTime ?? false) || d.realTime === true,
      delaySec: prev?.delaySec ?? (typeof d.delay === 'number' ? d.delay : undefined),
      scheduledMs: prev?.scheduledMs ?? schedMs,
      // A run only counts as cancelled when no source still runs it.
      cancelled: (prev?.cancelled ?? true) && d.cancelled === true,
      route: prev?.route ?? (d.route ? runRoute(seg, d.route.shortName) : undefined),
      tripId: prev?.tripId ?? d.trip?.id,
    })
  }
  return [...byMs.entries()]
    .sort((a, b) => a[0] - b[0])
    .map(([ms, info]) => ({
      ms,
      realTime: info.realTime,
      delaySec: info.delaySec,
      scheduledMs: info.scheduledMs,
      cancelled: info.cancelled,
      route: info.route,
      tripId: info.tripId,
      label: formatClock(new Date(ms)),
    }))
}

/**
 * The runs the board shows. Windowed on NOW (not the selected run): a tail of
 * recently-departed runs (struck context) stays put when the rider picks a
 * later train, plus the next ~hour of upcoming service — always extended
 * through the planned run so the selection is never sliced out of view.
 */
export function boardWindow(
  runs: DepartureOption[],
  nowMs: number,
  plannedMs: number,
): DepartureOption[] {
  const cutoff = nowMs - 30_000
  const upcoming = runs.filter((d) => d.ms >= cutoff)
  const selIdx = upcoming.findIndex((d) => Math.abs(d.ms - plannedMs) < 30_000)
  const earlier = runs.filter((d) => d.ms < cutoff).slice(-8)
  const current = upcoming.slice(0, Math.max(12, selIdx + 2))
  return [...earlier, ...current]
}

/**
 * The alert naming this exact run. The leg's own alerts already have a card
 * above the board, and repeating them on twelve chips is noise.
 */
export function runAlert(
  alerts: ServiceAlert[],
  tripId: string | undefined,
): ServiceAlert | undefined {
  return tripId
    ? alerts.find((a) =>
        a.informedEntities.some(
          (e) => e.tripId && e.tripId === splitFeedId(tripId).localId,
        ),
      )
    : undefined
}

/** The facts about one run on the board, given how reachable it is. */
export function departureCard(
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  segment: any,
  dep: DepartureOption,
  state: DepartureReachability,
  nowMs: number,
  alert: ServiceAlert | undefined,
  doubtful = false,
): DepCard {
  const planned = isCurrentDeparture(segment, dep.ms)
  const departed = state === 'departed'
  // The reachability hints stand even on the selected card — you still have to
  // rush for (or have likely missed) it — so `planned` doesn't suppress them.
  const unreachable = state === 'unreachable'
  const run = state === 'run'
  const hurry = state === 'hurry'
  const cancelled = dep.cancelled === true
  const mayNotRun = doubtful && !departed && !cancelled
  const { lead, sub } = depCountdown(dep.ms, nowMs)
  const arriving = !departed && !cancelled && lead === 'now'
  const name = dep.route?.shortName ?? segment.lineName
  const switchTo = `Switch to the ${name} at ${dep.label}`

  // Only worth showing the timetable alongside the prediction when they
  // actually disagree — otherwise every live card grows a redundant second time.
  const delaySec = dep.delaySec
  const offSchedule =
    delaySec != null &&
    Math.abs(delaySec) >= DELAY_NOTICE_SEC &&
    dep.scheduledMs != null
  const scheduledSub = offSchedule
    ? formatClockCompact(new Date(dep.scheduledMs!))
    : undefined
  const delayPhrase = offSchedule
    ? delaySec! > 0
      ? `${Math.round(delaySec! / 60)} min late`
      : `${Math.round(-delaySec! / 60)} min early`
    : null

  return {
    planned,
    departed,
    unreachable,
    run,
    hurry,
    arriving,
    cancelled,
    mayNotRun,
    alert,
    live: dep.realTime,
    clickable: !planned,
    lead,
    sub,
    scheduledSub,
    delaySec,
    route: dep.route,
    // The tooltip spells out what each badge means the first time someone
    // hovers one, and always says the run is still selectable — the badges
    // are a read on your chances, not a refusal.
    title: cancelled
      ? `Cancelled — the ${name} at ${dep.label} isn't running`
      : mayNotRun
        ? `May not run — a later ${name} is being tracked but this one isn't`
      : planned
        ? joinStatus('Planned departure', delayPhrase)
        : departed
          ? `Departed at ${dep.label}`
          : unreachable
            ? `You may miss this one — the ${name} leaves at ${dep.label}, sooner than you can reach the stop. Pick it anyway if you're closer than we think`
            : run
              ? `Catchable if you run — the ${name} leaves at ${dep.label}`
              : hurry
              ? `Catchable if you hurry — the ${name} leaves at ${dep.label}`
              : joinStatus(switchTo, delayPhrase),
  }
}
