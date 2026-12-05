import type { ServiceAlert } from '@/types/transit.types'

/** One run a rider could board, as the trip page lists it. */
export interface DepartureOption {
  ms: number
  label: string
  /** True when the time comes from a GTFS-RT prediction, not the schedule. */
  realTime: boolean
  /** Signed seconds against the timetable (+late, -early); realtime runs only. */
  delaySec?: number
  /** Timetabled departure, shown struck beside the live time when they differ. */
  scheduledMs?: number
  /** The operator has pulled this run. Kept on the board as an explanation
   *  rather than silently vanishing. */
  cancelled?: boolean
  /** Which route this departure is — shown on merged "4 or 5" boards so the
   *  rider knows whether each run is the 4 or the 5. */
  route?: { shortName?: string; color?: string; textColor?: string }
  /** The run's GTFS trip, so a trip-scoped service alert can find its chip. */
  tripId?: string
}

/** What is true about a run. Purely factual — how any of it *looks* is the
 *  board's business, not this view's:
 *   • planned     — the run the trip currently boards
 *   • departed    — already gone
 *   • unreachable — upcoming, but probably not on foot in time
 *   • hurry       — you'd make it with less than your margin spare
 *   • arriving    — imminent, i.e. "now"
 *   • cancelled   — pulled by the operator
 *   • live        — the time is a GTFS-RT prediction rather than the schedule
 *   • delaySec    — how far that prediction sits off the timetable
 *  Every card stays selectable regardless — the rider may well know something
 *  the estimate doesn't. */
export interface DepCard {
  planned: boolean
  departed: boolean
  unreachable: boolean
  run: boolean
  hurry: boolean
  arriving: boolean
  cancelled: boolean
  /** Untracked while a later run of the line is tracked. */
  mayNotRun: boolean
  /** Published about this specific run, not the whole leg. */
  alert?: ServiceAlert
  live: boolean
  clickable: boolean
  lead: string
  sub: string
  /** Timetabled time, when a live prediction has superseded it. */
  scheduledSub?: string
  delaySec?: number
  route?: DepartureOption['route']
  title: string
}

/**
 * One card on the board: the run, plus the plain facts about it. The caller
 * describes *what is true*; this component decides how that looks. Nothing
 * here is a gate — every run stays selectable, because the rider knows their
 * own situation better than a walking estimate does.
 */
export interface BoardCard {
  ms: number
  route?: { shortName?: string; color?: string; textColor?: string }
  card: {
    /** Countdown, e.g. "5 min" / "now" / "3m ago". */
    lead: string
    /** Clock time of the run. */
    sub?: string
    /** Timetabled time, when a live prediction has superseded it. */
    scheduledSub?: string
    /** Signed seconds off the timetable (+late / -early). */
    delaySec?: number
    title?: string
    planned?: boolean
    departed?: boolean
    unreachable?: boolean
    run?: boolean
    hurry?: boolean
    cancelled?: boolean
    mayNotRun?: boolean
    live?: boolean
    arriving?: boolean
    clickable?: boolean
    /** The agency has published something about this specific run — a
     *  cancellation note, a detour it's caught in. Leg-wide alerts belong on
     *  the leg, not on twelve identical chips. */
    alert?: ServiceAlert
  }
}
