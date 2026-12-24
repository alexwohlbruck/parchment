/**
 * The runs a rider could have boarded instead of the planned one: any run of
 * the leg's interchangeable routes leaving the boarding stop around the
 * planned time, and runs of other routes that also reach the alighting stop
 * or share the leg's next stop, so a rider on one that ends early can be told apart.
 */

import { sameRun } from './same-run'

export interface BoardDeparture {
  tripId: string
  route: {
    id: string
    feedId?: string
    shortName?: string
    longName?: string
    type?: number
    color?: string
    textColor?: string
  }
  headsign?: string
  directionId?: string
  departureTime: string
  arrivalTime?: string
  scheduledDepartureTime?: string
  realTime?: boolean
  cancelled?: boolean
}

export interface Board {
  departures?: BoardDeparture[]
}

export interface CandidateCall {
  stopId: string
  time: string
}

export type StopStatus = 'INCOMING_AT' | 'STOPPED_AT' | 'IN_TRANSIT_TO'

export interface LivePosition {
  lat: number
  lng: number
  at: string
  /** The stop the feed places the vehicle by, with `status`. */
  stopId?: string
  status?: StopStatus
  /** Worked out from its stop and predicted times rather than measured, as the NYC subway underground. */
  estimated?: boolean
}

export interface BoardingCandidate {
  tripId: string
  route: BoardDeparture['route']
  headsign?: string
  directionId?: string
  departureTime: string
  scheduledDepartureTime?: string
  realTime: boolean
  /** The leg's later stops this run calls at, with its time there. */
  calls: CandidateCall[]
  position?: LivePosition
}

export interface BoardingCandidates {
  candidates: BoardingCandidate[]
  /** The later stops whose boards were read in full; a run absent from one of them does not call there. */
  stops: string[]
}

export interface LiveVehicle {
  tripId?: string
  position: { lat: number; lng: number }
  timestamp: string
  stopId?: string
  stopStatus?: StopStatus
  estimated?: boolean
}

export const EARLY_MINUTES = 10
/** The furthest before the planned run a rider running early is looked for. */
export const MAX_EARLY_MINUTES = 30
export const LATE_MINUTES = 20
/** The furthest after the planned run a rider choosing a later one is looked for. */
export const MAX_LATE_MINUTES = 60
export const MAX_CANDIDATES = 8

const departuresOf = (boards: Board[]) => boards.flatMap((b) => b.departures ?? [])

/** A run's id without its `{date}_{time}_` prefix, which a realtime-only run stamps with each stop's own time. */
export const runKey = (tripId: string) => tripId.replace(/^\d{8}_\d{2}:\d{2}_/, '')
const timeOf = (d: BoardDeparture) => Date.parse(d.arrivalTime || d.departureTime)

export function boardingCandidates(input: {
  board: Board[]
  /** The leg's stops after boarding, in ride order; the last is where the rider gets off. */
  later: { stopId: string; boards: Board[] }[]
  plannedMs: number
  /** How early a run may leave; defaults to `EARLY_MINUTES` before the planned run. */
  fromMs?: number
  /** How late a run may leave; defaults to `LATE_MINUTES` after the planned run. */
  toMs?: number
  /** How many runs to keep, the nearest the planned one first. */
  limit?: number
  /** Short names of the leg's interchangeable routes, its own included. */
  routes: string[]
  directionId?: string
}): BoardingCandidate[] {
  const from = input.fromMs ?? input.plannedMs - EARLY_MINUTES * 60_000
  const to = input.toMs ?? input.plannedMs + LATE_MINUTES * 60_000
  const routes = new Set(input.routes)
  const alightId = input.later.at(-1)?.stopId
  const nextId = input.later[0]?.stopId
  const callsByTrip = new Map<string, Map<string, number>>()
  for (const stop of input.later) {
    for (const d of departuresOf(stop.boards)) {
      if (d.cancelled) continue
      const key = runKey(d.tripId)
      const calls = callsByTrip.get(key) ?? new Map<string, number>()
      if (!calls.has(stop.stopId)) calls.set(stop.stopId, timeOf(d))
      callsByTrip.set(key, calls)
    }
  }

  const seen = new Set<string>()
  const out: BoardingCandidate[] = []
  for (const d of departuresOf(input.board)) {
    const at = Date.parse(d.departureTime)
    const key = runKey(d.tripId)
    if (d.cancelled || seen.has(key) || Number.isNaN(at) || at < from || at > to) continue
    seen.add(key)
    const known = callsByTrip.get(key)
    const calls = input.later.flatMap((stop) => {
      const time = known?.get(stop.stopId)
      return time != null && time > at ? [{ stopId: stop.stopId, time: new Date(time).toISOString() }] : []
    })
    const sameDirection = input.directionId == null || d.directionId == null || String(d.directionId) === String(input.directionId)
    const interchangeable = !!d.route.shortName && routes.has(d.route.shortName) && sameDirection
    const reachesAlight = calls.some((c) => c.stopId === alightId)
    const sharesNextStop = !!nextId && calls[0]?.stopId === nextId
    if (!interchangeable && !reachesAlight && !sharesNextStop) continue
    out.push({
      tripId: d.tripId,
      route: d.route,
      headsign: d.headsign,
      directionId: d.directionId,
      departureTime: d.departureTime,
      scheduledDepartureTime: d.scheduledDepartureTime,
      realTime: !!d.realTime,
      calls,
    })
  }
  return out
    .sort((a, b) => Math.abs(Date.parse(a.departureTime) - input.plannedMs) - Math.abs(Date.parse(b.departureTime) - input.plannedMs))
    .slice(0, input.limit ?? MAX_CANDIDATES)
    .sort((a, b) => Date.parse(a.departureTime) - Date.parse(b.departureTime))
}

/** The earliest departure to look at: `EARLY_MINUTES` before the planned run, or back to `earliestMs` when the rider can make one sooner. */
export function earliestDeparture(plannedMs: number, earliestMs?: number): number {
  const usual = plannedMs - EARLY_MINUTES * 60_000
  if (earliestMs == null || Number.isNaN(earliestMs)) return usual
  return Math.min(usual, Math.max(earliestMs, plannedMs - MAX_EARLY_MINUTES * 60_000))
}

/** The latest departure to look at: `LATE_MINUTES` after the planned run, or on to `latestMs` when the rider is choosing a later one. */
export function latestDeparture(plannedMs: number, latestMs?: number): number {
  const usual = plannedMs + LATE_MINUTES * 60_000
  if (latestMs == null || Number.isNaN(latestMs)) return usual
  return Math.max(usual, Math.min(latestMs, plannedMs + MAX_LATE_MINUTES * 60_000))
}

export function withPositions(candidates: BoardingCandidate[], vehicles: LiveVehicle[]): BoardingCandidate[] {
  return candidates.map((candidate) => {
    const vehicle = vehicles.find((v) => v.tripId && sameRun(candidate.tripId, v.tripId))
    if (!vehicle) return candidate
    const position: LivePosition = { ...vehicle.position, at: vehicle.timestamp }
    if (vehicle.stopId && vehicle.stopStatus) Object.assign(position, { stopId: vehicle.stopId, status: vehicle.stopStatus })
    if (vehicle.estimated) position.estimated = true
    return { ...candidate, position }
  })
}

/** Stops before the alighting one always looked at, where a line that leaves the route early splits off. */
const TAIL_STOPS = 3

/** At most `max` of the leg's later stops: always the last few, the rest spread evenly from the first. */
export function sampleStops<T>(stops: T[], max: number): T[] {
  if (stops.length <= max) return stops
  const tail = Math.min(TAIL_STOPS + 1, max - 1)
  const head = stops.slice(0, -tail)
  const picks = max - tail
  const picked = Array.from({ length: picks }, (_, i) => head[Math.floor((i * head.length) / picks)])
  return [...picked, ...stops.slice(-tail)]
}
