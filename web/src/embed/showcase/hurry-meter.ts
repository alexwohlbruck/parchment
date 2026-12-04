/**
 * Walking to the station: the turn coming up, the hurry meter for the booked
 * train, and the runs to pick from. The clock is real; the walk's pace drifts,
 * so the spare time and the meter's thumb slide between calm and hurry.
 * Tapping the header folds the runs away; tapping a run books it.
 *
 * Where: the host's city when it has one (`near`, see live-plan.ts) — the
 * walk, the line, its colour, where it is headed and how far apart its runs
 * are, all from the host's plan to a landmark there — or else Boston: along
 * Beacon Street to Park Street, for the Red Line toward Alewife.
 *
 * The trip goes to the host (`plan`) for a map beside the meter to draw, and
 * booking a run moves it (`trip-focus`): the first train frames the walk to
 * the platform, a later one, with time in hand, the whole ride.
 */
import { defineAsyncComponent, h, onBeforeUnmount, ref, shallowRef } from 'vue'
import type { GuidanceProgress } from '@/stores/guidance/guidance.store'
import type { NavStep } from '@/lib/guidance/nav-route'
import type { VehicleCandidate, CandidateSet } from '@/lib/guidance/vehicle-switch'
import { followingRuns, runChoices, type RunChoice } from '@/lib/guidance/run-choices'
import { useNavigationPreferencesStore } from '@/stores/preferences/navigation-preferences.store'
import type { TripOption, TripsResponse } from '@/types/directions.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import type { EmbedTripFrame } from '../protocol'
import { sendToHost } from '../host'
import { BOSTON_TRIP_ID, bostonParkStreetPlan } from './fixtures/boston-park-street'
import { forMap, fromPlanner, hostCity, onLiveData, planCenter } from './live-plan'

const ManeuverBanner = defineAsyncComponent(() => import('@/components/guidance/ManeuverBanner.vue'))
const TransitApproach = defineAsyncComponent(() => import('@/components/guidance/transit/TransitApproach.vue'))
const RunPicker = defineAsyncComponent(() => import('@/components/guidance/transit/RunPicker.vue'))

const MIN = 60_000
/** The booked train leaves this long after the loop starts. */
const FIRST_LEAD_MIN = 7
/** The demo re-anchors to the clock this often, so the train never actually leaves. */
const CYCLE_MS = 2 * MIN
/** One swing of the walker's pace, fast to dawdling and back. */
const PACE_PERIOD_MS = 40_000
/** Spare time at the stop swings around this, by this much: from a little late to comfortably early. */
const SPARE_MID_SEC = 115
const SPARE_SWING_SEC = 155
const WALK_SPEED_MPS = 1.35

/** What the meter is about: the line, its runs, and the turn before the station. */
interface Scene {
  city: string
  line: { line: string; color: string; textColor: string; routeType: number; headsign: string }
  alightStop: string
  /** Each run's departure after the first's, and its ride to the alighting stop, in minutes. */
  runs: { afterMin: number; rideMin: number }[]
  turn: { streetName: string; modifier: NonNullable<NavStep['instruction']['modifier']>; text: string }
  /** From the start of the loop to the turn. */
  toTurnM: number
  coordinate: { lat: number; lng: number }
  /** The trip, for a map; and the one in it the meter is about. */
  plan: TripsResponse
  tripId: string
}

/** Boston: the MBTA Red Line, in its red; GTFS route type 1, subway. Park Street to Harvard is ten minutes or so. */
function bostonScene(): Scene {
  return {
    city: 'Boston',
    line: { line: 'RL', color: 'DA291C', textColor: 'FFFFFF', routeType: 1, headsign: 'Alewife' },
    alightStop: 'mbta:place-harsq',
    runs: [
      { afterMin: 0, rideMin: 10 },
      { afterMin: 6, rideMin: 10 },
      { afterMin: 14, rideMin: 11 },
    ],
    turn: { streetName: 'Park Street', modifier: 'right', text: 'Turn right onto Park Street' },
    toTurnM: 330,
    coordinate: { lat: 42.3576, lng: -71.0626 },
    plan: bostonParkStreetPlan(Date.now()),
    tripId: BOSTON_TRIP_ID,
  }
}

/** GTFS route types by the planner's names for them. */
const ROUTE_TYPES: Record<string, number> = { tram: 0, light_rail: 0, subway: 1, metro: 1, rail: 2, train: 2, bus: 3, ferry: 4 }

/**
 * A live plan's first walk to a station and the ride from it, as a scene;
 * null when no trip in it starts that way.
 */
function liveScene(plan: TripsResponse, city: string): Scene | null {
  const fits = (t: TripOption) => t.segments[0]?.mode === 'walking' && t.segments[1]?.mode === 'transit'
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const profiled = (t: TripOption) => ((t as any).departureProfile?.runs?.length ?? 0) >= 2
  const trip = plan.trips.find(t => fits(t) && profiled(t)) ?? plan.trips.find(fits)
  if (!trip) return null
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const walk = trip.segments[0]! as any
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const ride = trip.segments[1]! as any
  if (!ride.lineName) return null

  // The last named turn before the station, and how far along the walk it is.
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const steps = (walk.instructions ?? []) as any[]
  let along = 0
  type Turn = Scene['turn'] & { at: number; coordinate?: { lat: number; lng: number } }
  let turn: Turn | null = null
  for (const step of steps) {
    if (step.type === 'turn' && step.streetName && step.modifier) {
      turn = { streetName: step.streetName, modifier: step.modifier, text: step.text, at: along, coordinate: step.coordinate }
    }
    along += step.distance ?? 0
  }
  const station = ride.departureStop?.name ?? ''
  const fallbackTurn: Turn = { streetName: station, modifier: 'straight', text: station, at: Math.max(0, along - 150) }
  const shown = turn ?? fallbackTurn

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const profile = (trip as any).departureProfile?.runs as { departAt: string }[] | undefined
  const rideMin = Math.max(1, Math.round((ride.duration ?? 600) / 60))
  const first = profile?.[0] ? Date.parse(profile[0].departAt) : NaN
  // The next three distinct departures: a profile can list two runs in the same minute.
  const offsets = profile && Number.isFinite(first)
    ? [...new Set(profile.map(r => Math.round((Date.parse(r.departAt) - first) / MIN)))].filter(m => m >= 0).sort((x, y) => x - y)
    : []
  const runs = (offsets.length >= 3 ? offsets.slice(0, 3) : [0, 6, 14]).map(afterMin => ({ afterMin, rideMin }))

  return {
    city,
    line: {
      line: String(ride.lineName),
      color: String(ride.lineColor ?? '666666').replace('#', ''),
      textColor: String(ride.lineTextColor ?? 'FFFFFF').replace('#', ''),
      routeType: ROUTE_TYPES[String(ride.routeType)] ?? (typeof ride.routeType === 'number' ? ride.routeType : 3),
      headsign: String(ride.headsign ?? ride.arrivalStop?.name ?? ''),
    },
    alightStop: String(ride.arrivalStop?.id ?? ride.arrivalStop?.name ?? 'alight'),
    runs,
    turn: { streetName: shown.streetName, modifier: shown.modifier, text: shown.text },
    // The loop walks the last stretch before the turn, at most a few blocks of it.
    toTurnM: Math.min(400, Math.max(160, shown.at)),
    coordinate: shown.coordinate ?? walk.geometry?.[walk.geometry.length - 1] ?? { lat: 0, lng: 0 },
    plan: { ...plan, trips: [trip] },
    tripId: trip.id,
  }
}

/** The runs the feed reports for the platform, relative to the loop's start. */
function candidates(scene: Scene, anchorMs: number): CandidateSet {
  const firstMs = anchorMs + FIRST_LEAD_MIN * MIN
  return {
    candidates: scene.runs.map((r, i): VehicleCandidate => {
      const departureMs = firstMs + r.afterMin * MIN
      return {
        ...scene.line,
        tripId: `run-${i}`,
        departureMs,
        realTime: true,
        calls: [{ stop: scene.alightStop, timeMs: departureMs + r.rideMin * MIN }],
      }
    }),
    known: [scene.alightStop],
  }
}

function step(scene: Scene, index: number, instruction: Partial<NavStep['instruction']> & { type: string }): NavStep {
  return {
    index,
    segmentIndex: 0,
    startDistance: index * 120,
    instruction: { text: '', coordinate: scene.coordinate, distance: 0, duration: 0, ...instruction },
  }
}

/** The turn coming up, then board. */
function progress(scene: Scene, distanceToNext: number): GuidanceProgress {
  return {
    remainingSeconds: 28 * 60,
    remainingMeters: 5400,
    stepIndex: 0,
    next: step(scene, 1, { type: 'turn', ...scene.turn }),
    then: step(scene, 2, { type: 'board', text: `Board the ${scene.line.line}` }),
    distanceToNext,
    speedLimitKmh: null,
    puck: {
      position: scene.coordinate,
      bearing: 60,
      s: 0,
      speed: WALK_SPEED_MPS,
      snapped: true,
      stepIndex: 0,
      estimated: false,
    },
    turnAround: null,
  }
}

export default {
  render: () => {
    const navigationPreferences = useNavigationPreferencesStore()
    const near = hostCity()
    const scene = shallowRef<Scene | null>(near ? null : bostonScene())
    const now = ref(Date.now())
    let anchor = now.value
    const booked = ref('run-0')
    const picking = ref(true)

    /** The first train is a dash to the platform; a later one, time for the whole ride. */
    const frameFor = (tripId: string): EmbedTripFrame => (tripId === 'run-0' ? 'first-leg' : 'trips')

    function use(next: Scene, live: boolean) {
      scene.value = next
      anchor = Date.now()
      const [origin, destination] = next.plan.request.waypoints
      sendToHost({
        type: 'plan',
        plan: forMap(next.plan) as never,
        show: [next.tripId],
        live,
        city: next.city,
        origin: origin?.name ?? '',
        destination: destination?.name ?? '',
        center: planCenter(next.plan),
        frame: frameFor(booked.value),
      })
    }

    if (near) {
      // The host's plan for its city; until it comes, the meter's loading card.
      onLiveData((plans) => {
        void fromPlanner(plans.transit, plans.pair).then((plan) => {
          const live = plan && liveScene(plan, plans.city)
          if (live) use(live, plans.live)
        })
      })
    } else {
      queueMicrotask(() => use(scene.value!, false))
    }

    const timer = setInterval(() => {
      now.value = Date.now()
      if (now.value - anchor >= CYCLE_MS) anchor += CYCLE_MS * Math.floor((now.value - anchor) / CYCLE_MS)
    }, 1000)
    onBeforeUnmount(() => clearInterval(timer))

    function book({ candidate }: RunChoice) {
      booked.value = candidate.tripId
      if (scene.value) sendToHost({ type: 'trip-focus', ids: [scene.value.tripId], frame: frameFor(candidate.tripId) })
    }

    return () => {
      const s = scene.value
      if (!s) return h('div', { class: 'nav-card h-64 animate-pulse m-2' })
      const nowMs = now.value
      const elapsed = nowMs - anchor
      const set = candidates(s, anchor)
      const bookedRun = set.candidates.find(c => c.tripId === booked.value) ?? set.candidates[0]!
      // The walk is what's left once the spare time is taken out of the first train's lead.
      const spareSec = SPARE_MID_SEC + SPARE_SWING_SEC * Math.sin((2 * Math.PI * elapsed) / PACE_PERIOD_MS)
      const firstLeadSec = (set.candidates[0]!.departureMs - nowMs) / 1000
      const toStopSec = Math.max(0, firstLeadSec - spareSec)
      const choices = runChoices({
        set,
        bookedTripId: bookedRun.tripId,
        bookedMs: bookedRun.departureMs,
        alightStop: s.alightStop,
        nowMs,
        toStopSec,
        runFactor: navigationPreferences.runPace,
      })
      const segment = {
        lineName: s.line.line,
        lineColor: s.line.color,
        lineTextColor: s.line.textColor,
        headsign: s.line.headsign,
      }

      return h('div', { class: 'flex flex-col gap-2 p-2' }, [
        h('div', { class: 'nav-card overflow-hidden' }, [
          h(ManeuverBanner, {
            progress: progress(s, Math.max(15, s.toTurnM - (elapsed / 1000) * WALK_SPEED_MPS)),
            status: 'navigating',
            destination: null,
            metric: false,
          }),
          h(TransitApproach, {
            class: 'border-t px-5 py-3',
            departureMs: bookedRun.departureMs,
            segment,
            nowMs,
            toStopSec,
            onFoot: true,
            later: followingRuns(choices, bookedRun.departureMs),
            open: picking.value,
            onToggle: () => (picking.value = !picking.value),
          }),
        ]),
        picking.value
          ? h(RunPicker, {
              class: 'nav-card px-5 py-2',
              choices,
              stopNames: new Map(),
              loading: false,
              nowMs,
              onChoose: book,
            })
          : null,
      ])
    }
  },
} satisfies ShowcaseEntry
