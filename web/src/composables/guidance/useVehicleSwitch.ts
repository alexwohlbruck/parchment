import type { TransitRouteType } from '@/types/trip.types'
import { onScopeDispose, shallowRef, watch } from 'vue'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { rideStops, secondsToStop } from '@/lib/guidance/transit-progress'
import { earlierRun, liveRun, rankCandidates, RETIME_MS, RideObserver, vehicleVerdict, type CandidateSet, type RankedCandidate, type VehicleCandidate } from '@/lib/guidance/vehicle-switch'
import { approachOf, closingSpeed, CLOSING_WINDOW_MS, hasLeft, liveDepartureMs, ridePace, retimedRun, type Approach, type BoardingPath } from '@/lib/guidance/vehicle-approach'
import { pointAt } from '@/lib/guidance/nav-route'
import type { EarlyExit } from '@/lib/guidance/run-choices'
import type { RerouteSegment } from '@/services/guidance/reroute.service'
import { fetchVehicleCandidates } from '@/services/guidance/vehicle-candidates.service'
import { guidanceClock } from '@/services/guidance/guidance-clock'
import { guidanceEngine } from '@/services/guidance/guidance-engine.service'

const REFRESH_MS = 30_000
/** Waiting at the stop, the vehicle's whereabouts are what the rider is watching. */
const WAITING_REFRESH_MS = 15_000
/** Soon after a run seems gone, check the feed hasn't just got it running late. */
const MISSED_REFRESH_MS = 15_000
/** Long enough into the ride that an unanswered question has nothing left to settle. */
const GIVE_UP_AFTER_MS = 15 * 60_000
/** Time in hand, beyond the walk to the stop, before an earlier run is worth switching to. */
const CATCH_MARGIN_MS = 60_000

interface Watch {
  segmentIndex: number
  segment: unknown
  plannedTripId: string | undefined
  /** The rider picked this run, so a sooner one isn't swapped in for it. */
  chosen: boolean
  alightStop: string | null
  observer: RideObserver
  set: CandidateSet | null
  fetchedAt: number
  fetching: boolean
  done: boolean
  ridingSinceMs: number | null
  /** The booked run seen gone past the stop; a vehicle only gets further away after that. */
  left: { tripId: string; atMs: number } | null
  /** The booked run's recent distances from the stop, to tell how fast it is coming. */
  track: { tripId: string; atMs: number; meters: number }[]
}

export interface VehicleQuestion {
  segmentIndex: number
  options: RankedCandidate[]
  routeType?: number | TransitRouteType
}

/** Works out which run the rider actually boarded, retargets the ride to it, and asks when it can't tell. */
export function useVehicleSwitch() {
  const guidance = useGuidanceStore()
  const question = shallowRef<VehicleQuestion | null>(null)
  let current: Watch | null = null
  let retargeting = false
  let queued: VehicleCandidate | null = null

  function watchFor(segmentIndex: number): Watch | null {
    const route = guidance.route
    const segment = guidance.segments[segmentIndex]
    if (!route || segment?.mode !== 'transit') return null
    const stops = rideStops(route, segmentIndex, segment)
    return {
      segmentIndex,
      segment,
      plannedTripId: segment.tripId,
      chosen: false,
      alightStop: stops.at(-1)?.key ?? null,
      observer: new RideObserver(stops),
      set: null,
      fetchedAt: 0,
      fetching: false,
      done: false,
      ridingSinceMs: null,
      left: null,
      track: [],
    }
  }

  async function refresh(watched: Watch) {
    watched.fetching = true
    watched.fetchedAt = Date.now()
    try {
      const set = await fetchVehicleCandidates(guidance.segments[watched.segmentIndex], readyAt(watched, guidanceClock.now()))
      if (!set || current !== watched) return
      watched.set = set
      if (guidance.transit?.kind !== 'riding') retime(watched, set)
    } finally {
      watched.fetching = false
    }
  }

  /** Before boarding, the soonest run the rider can still make is the one to wait for: an earlier one, else the booked run as the feed times it. */
  function retime(watched: Watch, set: CandidateSet) {
    const segment = guidance.segments[watched.segmentIndex]
    const nowMs = guidanceClock.now()
    const ready = readyAt(watched, nowMs)
    const earlier = ready != null && !watched.chosen ? earlierRun(segment, set, ready, watched.alightStop) : null
    if (earlier) {
      watched.plannedTripId = earlier.tripId
      return void retarget(watched, earlier)
    }
    const booked = set.candidates.find(c => c.tripId === segment.tripId)
    const approach = booked ? approachTo(watched.segmentIndex, booked, nowMs) : null
    if (booked && approach) retimeFromPosition(watched, booked, approach, set.known, nowMs)
    const gone = !!booked && watched.left?.tripId === booked.tripId
    guidance.setBoardingApproach(approach && { segmentIndex: watched.segmentIndex, ...approach, passed: approach.passed || gone })
    if (booked && approach) return
    const run = liveRun(segment, set, nowMs)
    if (run) void guidance.retimeRide(watched.segmentIndex, run, set.known)
  }

  /** Where the booked run stands relative to the boarding stop, while it has a recent fix. */
  function approachTo(segmentIndex: number, run: VehicleCandidate, nowMs: number): Approach | null {
    const path = boardingPath(segmentIndex)
    return path && run.position ? approachOf(path, run.position, nowMs) : null
  }

  function boardingPath(segmentIndex: number): BoardingPath | null {
    const route = guidance.route
    const segment = guidance.segments[segmentIndex]
    if (!route || !segment) return null
    const stops = rideStops(route, segmentIndex, segment)
    const board = stops[0], alight = stops.at(-1)
    if (!board || !alight) return null
    return { route, boardS: board.s, alightS: alight.s, stop: segment.departureStop?.location ?? pointAt(route, board.s) }
  }

  function closingOf(watched: Watch, tripId: string, approach: Approach): number | null {
    const kept = watched.track.filter(f => f.tripId === tripId && approach.atMs - f.atMs <= CLOSING_WINDOW_MS && f.atMs < approach.atMs)
    watched.track = [...kept, { tripId, atMs: approach.atMs, meters: approach.meters }]
    return closingSpeed(watched.track)
  }

  /** The booked run's departure from where its vehicle is, which outlasts a prediction the feed has let lapse. */
  function retimeFromPosition(watched: Watch, run: VehicleCandidate, approach: Approach, known: string[], nowMs: number) {
    const segment = guidance.segments[watched.segmentIndex]
    const path = boardingPath(watched.segmentIndex)
    if (!segment?.startTime || !segment.endTime || !path) return
    const plannedMs = new Date(segment.startTime).getTime()
    const pace = ridePace(path, plannedMs, new Date(segment.endTime).getTime())
    const left = watched.left?.tripId === run.tripId ? watched.left : null
    const departureMs = left ? left.atMs : liveDepartureMs(approach, run.departureMs, pace, nowMs, closingOf(watched, run.tripId, approach))
    if (!left && hasLeft(approach, run.departureMs, nowMs)) watched.left = { tripId: run.tripId, atMs: departureMs }
    if (Math.abs(departureMs - plannedMs) < RETIME_MS) return
    void guidance.retimeRide(watched.segmentIndex, retimedRun(run, departureMs), known)
  }

  /** When the rider could be at the stop for this ride, or null while not headed for it. */
  function readyAt(watched: Watch, nowMs: number): number | null {
    const stage = guidance.transit
    const route = guidance.route
    const puck = guidance.progress?.puck
    if (!stage || !route || !puck || stage.segmentIndex !== watched.segmentIndex) return null
    if (stage.kind !== 'to-stop' && stage.kind !== 'wait') return null
    return nowMs + secondsToStop(route, stage, puck.s) * 1000 + CATCH_MARGIN_MS
  }

  async function retarget(watched: Watch, candidate: VehicleCandidate) {
    if (!watched.set) return
    if (retargeting) {
      queued = candidate
      return
    }
    retargeting = true
    try {
      await guidance.retargetRide(watched.segmentIndex, candidate, watched.set.known)
    } finally {
      retargeting = false
    }
    const next = queued
    queued = null
    if (next && current === watched) await retarget(watched, next)
  }

  function settle(watched: Watch, candidate: VehicleCandidate | null) {
    watched.done = true
    question.value = null
    if (candidate) void retarget(watched, candidate)
  }

  function tick() {
    const stage = guidance.transit
    const puck = guidance.progress?.puck
    const route = guidance.route
    if (!stage || !puck || !route || stage.kind === 'missed-stop') return
    if (current?.segmentIndex !== stage.segmentIndex || current.segment !== guidance.segments[stage.segmentIndex]) {
      question.value = null
      current = watchFor(stage.segmentIndex)
    }
    const watched = current
    if (!watched) return
    const nowMs = guidanceClock.now()
    const riding = stage.kind === 'riding'
    if (riding) {
      watched.ridingSinceMs ??= nowMs
      followVehicle(watched)
    }
    if (watched.done) return
    // An estimated puck follows the plan's timetable, so it says nothing about which run this is.
    const estimated = guidance.rideEstimate != null && !guidance.rideEstimate.fresh
    const fix = guidanceEngine.diagnostics?.lastFix
    const fixMs = fix ? fix.t * 1000 + nowMs - Date.now() : undefined
    if ((puck.snapped || riding) && !estimated) watched.observer.update({ s: puck.s, speed: puck.speed, snapped: puck.snapped, position: puck.position, nowMs, fixMs })

    const due = Date.now() - watched.fetchedAt > refreshMs(stage.kind)
    if (due && !watched.fetching) void refresh(watched)

    // Underground there is often no fix to time the boarding by, so the runs that could have left between sightings stand.
    const boardedAt = watched.observer.boardedAtMs ?? watched.ridingSinceMs
    if (!riding || !watched.set || boardedAt == null) return
    if (nowMs - boardedAt > GIVE_UP_AFTER_MS) return settle(watched, null)
    const alightStop = watched.set.known.includes(watched.alightStop ?? '') ? watched.alightStop : null
    const verdict = vehicleVerdict(rankCandidates(watched.set, watched.observer.evidence(watched.ridingSinceMs), watched.plannedTripId, nowMs), alightStop)
    if (verdict.kind === 'settled') return settle(watched, verdict.candidate)
    if (verdict.kind === 'unknown') return
    const best = verdict.kind === 'guess' ? verdict.candidate : verdict.options[0].candidate
    if (guidance.segments[watched.segmentIndex]?.tripId !== best.tripId) void retarget(watched, best)
    if (verdict.kind === 'guess') {
      question.value = null
      return
    }
    const asked = question.value
    const ids = (q: VehicleQuestion | null) => q?.options.map(o => o.candidate.tripId).join() ?? ''
    const next = { segmentIndex: watched.segmentIndex, options: verdict.options, routeType: best.routeType ?? guidance.segments[watched.segmentIndex]?.routeType }
    if (ids(asked) !== ids(next)) question.value = next
    if (!asked) guidance.askWhichVehicle(watched.segmentIndex)
  }

  function refreshMs(kind: string): number {
    if (kind === 'missed-vehicle') return MISSED_REFRESH_MS
    return kind === 'wait' ? WAITING_REFRESH_MS : REFRESH_MS
  }

  /** Keeps the ride estimate told where the rider's own run is, for as long as the feed places it. */
  function followVehicle(watched: Watch) {
    if (watched.done && Date.now() - watched.fetchedAt > REFRESH_MS && !watched.fetching) void refresh(watched)
    const tripId = guidance.segments[watched.segmentIndex]?.tripId
    const position = watched.set?.candidates.find(c => c.tripId === tripId)?.position
    if (position) guidance.observeRideVehicle(watched.segmentIndex, position, position.atMs)
  }

  /** The rider's own pick of run for ride `segmentIndex`, before boarding; `early` when it lets them off before the planned stop. */
  async function choose(segmentIndex: number, candidate: VehicleCandidate, known: string[], early?: { exit: EarlyExit; walk: RerouteSegment }) {
    if (current?.segmentIndex === segmentIndex) {
      current.plannedTripId = candidate.tripId
      current.chosen = true
    }
    if (early) guidance.rideToExit(segmentIndex, candidate, known, early.exit, early.walk)
    else await guidance.retargetRide(segmentIndex, candidate, known)
  }

  /** The rider's answer; null is "none of these", which keeps the current guess. */
  function answer(candidate: VehicleCandidate | null) {
    if (current) settle(current, candidate)
  }

  const stop = watch(() => guidance.progress, tick)
  onScopeDispose(stop)

  return { question, answer, choose }
}
