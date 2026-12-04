import { approachReach, isOutOfReach, type DepartureReachability } from '@/lib/transit/transit-reachability'
import { SAME_RUN_MS } from '@/lib/transit/transit-run'
import type { CandidateSet, VehicleCandidate } from './vehicle-switch'

/** Where a run that leaves the route before the planned stop lets the rider off, and the walk on from there. */
export interface EarlyExit {
  stop: string
  timeMs: number
  walkSec: number
}

export interface RunChoice {
  candidate: VehicleCandidate
  reach: DepartureReachability
  /** At the stop the rider gets off, where the feed knows it. */
  arrivalMs?: number
  /** At the destination, once the walk from the stop is known. */
  doorMs?: number
  /** Set when this run gets the rider off before the planned stop. */
  exit?: EarlyExit
  /** Time left over at the stop before it leaves, at a walk. */
  spareSec: number
  booked: boolean
  /** Gets the rider to the door first, of the runs still in reach. */
  soonest: boolean
}

export interface RunChoiceInput {
  set: CandidateSet
  bookedTripId?: string
  /** Stands in for the booked run when its trip id is unknown. */
  bookedMs: number
  alightStop: string | null
  nowMs: number
  toStopSec: number
  runFactor?: number | null
  /** The walk from the planned stop to the destination, when the ride is the last before it. */
  walkSec?: number | null
  /** Walks to the destination from the ride's other stops, by stop key, as they are fetched. */
  walks?: ReadonlyMap<string, number | null>
}

const MAX_CHOICES = 8
/** The longest walk offered from a stop before the planned one. */
export const MAX_EXIT_WALK_SEC = 15 * 60

/**
 * The runs still to leave, soonest first, the booked one marked: those that get the rider off where planned and,
 * when only a walk follows, those leaving the route a stop or two early that are no slower to the door.
 * A run is only left out when it is seen further down the line but not at the rider's stop; one that can't be traced stays.
 */
export function runChoices(input: RunChoiceInput): RunChoice[] {
  const { set, alightStop, nowMs, toStopSec } = input
  const alightKnown = alightStop != null && set.known.includes(alightStop)
  const bookedId = input.bookedTripId ?? closestRun(set.candidates, input.bookedMs)?.tripId
  const walkMs = input.walkSec != null ? input.walkSec * 1000 : null
  const listed = set.candidates.flatMap((candidate): RunChoice[] => {
    const reach = approachReach(candidate.departureMs, nowMs, toStopSec, input.runFactor ?? null)
    if (reach === 'departed') return []
    const booked = candidate.tripId === bookedId
    const spareSec = (candidate.departureMs - nowMs) / 1000 - toStopSec
    const base = { candidate, reach, spareSec, booked, soonest: false }
    const arrivalMs = alightKnown ? candidate.calls.find(c => c.stop === alightStop)?.timeMs : undefined
    if (arrivalMs != null || !alightKnown || !candidate.calls.length) {
      return [{ ...base, arrivalMs, doorMs: arrivalMs != null && walkMs != null ? arrivalMs + walkMs : undefined }]
    }
    const exit = walkMs != null ? earlyExit(candidate, input.walks) : null
    return exit ? [{ ...base, exit, doorMs: exit.timeMs + exit.walkSec * 1000 }] : []
  })
  const kept = listed.filter(choice => !choice.exit || beatsPlannedRuns(choice, listed))
  const choices = kept.sort((a, b) => a.candidate.departureMs - b.candidate.departureMs).slice(0, MAX_CHOICES)
  return markSoonest(choices)
}

/** The last of the ride's stops a run calls at, when the walk on from there is known and short enough. */
function earlyExit(candidate: VehicleCandidate, walks?: ReadonlyMap<string, number | null>): EarlyExit | null {
  const last = candidate.calls.at(-1)
  const walkSec = last ? walks?.get(last.stop) : null
  if (!last || walkSec == null || walkSec > MAX_EXIT_WALK_SEC) return null
  return { stop: last.stop, timeMs: last.timeMs, walkSec }
}

/** No later to the door than the next run to the planned stop that leaves with it or after. */
function beatsPlannedRuns(choice: RunChoice, all: RunChoice[]): boolean {
  if (choice.doorMs == null) return false
  const next = all
    .filter(c => !c.exit && c.doorMs != null && c.candidate.departureMs >= choice.candidate.departureMs)
    .sort((a, b) => a.candidate.departureMs - b.candidate.departureMs)[0]
  return !next || choice.doorMs <= next.doorMs!
}

function markSoonest(choices: RunChoice[]): RunChoice[] {
  const inReach = choices.filter(c => c.doorMs != null && !isOutOfReach(c.reach))
  const best = inReach.sort((a, b) => a.doorMs! - b.doorMs!)[0]
  const differs = choices.some(c => c.exit)
  return choices.map(c => (differs && c === best ? { ...c, soonest: true } : c))
}

/** The runs to the planned stop listed after the booked one, for the line that names what follows it. */
export function followingRuns(choices: RunChoice[], bookedMs: number, count = 2): RunChoice[] {
  return choices.filter(c => !c.booked && !c.exit && c.candidate.departureMs > bookedMs + SAME_RUN_MS).slice(0, count)
}

/** The ride's stops before the planned one where some run leaves the route, so the walk from each can be fetched. */
export function exitStops(set: CandidateSet, alightStop: string | null): string[] {
  if (alightStop == null || !set.known.includes(alightStop)) return []
  const stops = set.candidates.flatMap(c => {
    const last = c.calls.at(-1)
    return last && !c.calls.some(call => call.stop === alightStop) ? [last.stop] : []
  })
  return [...new Set(stops)]
}

function closestRun(runs: VehicleCandidate[], ms: number): VehicleCandidate | undefined {
  const near = runs.filter(r => Math.abs(r.departureMs - ms) <= SAME_RUN_MS)
  return near.sort((a, b) => Math.abs(a.departureMs - ms) - Math.abs(b.departureMs - ms))[0]
}
