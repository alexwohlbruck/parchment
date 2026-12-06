import type { TripOption, TripsResponse } from '@/types/directions.types'
import type { WaypointTimeConstraint } from '@/types/map.types'

/**
 * A multi-stop trip planned one leg at a time.
 *
 * How someone gets from the second stop to the third depends on when they
 * leave it, and with transit that can change everything. So a leg is only
 * planned once its start is known: the trip's departure, a time set on the
 * stop, a stay after the leg before, or the rider saying they're leaving now.
 */

/**
 * `waiting`: nothing says when the rider leaves this stop, so they'll plan
 * it when they're ready. `pending`: it starts when the leg before ends,
 * which is still being planned.
 */
export type LegStatus = 'waiting' | 'pending' | 'loading' | 'ready' | 'failed'

export interface LegPlan {
  /** The inputs it was planned from. A leg whose inputs change is planned again. */
  key: string
  status: LegStatus
  response: TripsResponse | null
  /** The option this leg is taken with: the rider's choice, or the recommended one until they make it. */
  pickId: string | null
}

/** Neither set means leaving now. */
export interface LegTiming {
  departAt?: string
  arriveBy?: string
}

interface TimingInputs {
  /** The trip's own departure, for the first leg. Null leaves now. */
  departureTime: string | null
  /** When the trip taken on the leg before reaches this stop. */
  previousArrival: Date | null
  /** Whether the leg before is still being planned. */
  previousPending: boolean
  /** The rider is at this stop and setting off now. */
  leavingNow: boolean
}

const at = (time: number) => new Date(time).toISOString()

/** When a leg sets off, given the instructions on the stops at either end. */
export function legTiming(
  index: number,
  constraints: (WaypointTimeConstraint | null | undefined)[],
  inputs: TimingInputs,
): LegTiming | 'waiting' | 'pending' {
  const here = constraints[index]
  const next = constraints[index + 1]
  const arriveBy = next?.mode === 'arriveBy' ? next.time : undefined
  const deadline = arriveBy ? { arriveBy } : {}

  if (index === 0) {
    return inputs.departureTime ? { departAt: inputs.departureTime, ...deadline } : deadline
  }
  if (inputs.leavingNow) return deadline

  const leaveAfter = here?.mode === 'departAfter' && here.time ? Date.parse(here.time) : null
  const ready = inputs.previousArrival
    ? inputs.previousArrival.getTime() + (here?.dwellTime ?? 0) * 60_000
    : null

  if (leaveAfter !== null) {
    return { departAt: at(ready !== null ? Math.max(leaveAfter, ready) : leaveAfter), ...deadline }
  }
  if (here?.dwellTime) {
    if (ready !== null) return { departAt: at(ready), ...deadline }
    return inputs.previousPending ? 'pending' : 'waiting'
  }
  // A deadline at the far end is enough to plan backwards from.
  if (arriveBy) return deadline
  return 'waiting'
}

/** The option a leg is taken with. */
export function legPick(plan: LegPlan | undefined): TripOption | undefined {
  if (!plan?.response || !plan.pickId) return undefined
  return plan.response.trips.find(trip => trip.id === plan.pickId)
}

/**
 * The first leg of the stretch the active leg belongs to.
 *
 * Legs already chosen run straight into the active one, so its options are
 * shown carrying on from them. A leg the rider set off on fresh starts a
 * stretch of its own: the legs before it are behind them.
 */
export function stretchStart(plans: LegPlan[], active: number, leavingNow: readonly number[]): number {
  let start = active
  while (start > 0 && !leavingNow.includes(start) && legPick(plans[start - 1])) start--
  return start
}

/** Legs taken one after another, as one trip. */
export function stitchLegs(legs: TripOption[]): TripOption {
  const first = legs[0]
  const last = legs[legs.length - 1]
  if (legs.length === 1) return first

  const segments = legs.flatMap((leg, legIndex) =>
    leg.segments.map(segment => ({ ...segment, id: `leg-${legIndex}-${segment.id}`, legIndex })),
  )
  const costs = legs.map(leg => leg.cost?.total).filter(cost => !!cost)
  const oneCurrency = costs.length > 0 && costs.every(cost => cost.currency === costs[0].currency)
  const co2 = legs.reduce((sum, leg) => sum + (leg.co2Emissions ?? 0), 0)
  const startTime = new Date(first.startTime)
  const endTime = new Date(last.endTime)

  return {
    ...last,
    id: legs.map(leg => leg.id).join('+'),
    mode: first.mode,
    vehicleType: first.vehicleType,
    summary: {
      ...last.summary,
      totalDuration: Math.round((endTime.getTime() - startTime.getTime()) / 1000),
      totalDistance: legs.reduce((sum, leg) => sum + leg.summary.totalDistance, 0),
    },
    segments,
    startTime,
    endTime,
    cost: oneCurrency
      ? { total: { currency: costs[0].currency, amount: costs.reduce((sum, cost) => sum + cost.amount, 0) } }
      : undefined,
    co2Emissions: co2 || undefined,
    departureProfile: first.departureProfile,
  }
}

/**
 * The active leg's options, each carrying on from the legs chosen before it
 * in the same stretch, as one response the trip views can list.
 */
export function stretchResponse(plans: LegPlan[], start: number, active: number): TripsResponse | null {
  const own = plans[active]?.response
  if (!own) return null
  const before = plans.slice(start, active).map(legPick) as TripOption[]
  const trips = own.trips.map(option => stitchLegs([...before, option]))
  const legs = plans.slice(start, active + 1).map(plan => plan.response!)
  const waypoints = [legs[0].request.waypoints[0], ...legs.map(leg => leg.request.waypoints[1])]
    .map((waypoint, i) => ({ ...waypoint, id: `wp-${i}` }))

  return {
    ...own,
    request: { ...own.request, waypoints },
    trips,
    earliestStart: new Date(Math.min(...trips.map(trip => new Date(trip.startTime).getTime()))),
    latestEnd: new Date(Math.max(...trips.map(trip => new Date(trip.endTime).getTime()))),
  }
}

/** The legs chosen so far from the start of the trip, as one trip. */
export function chosenJourney(plans: LegPlan[]): TripOption | undefined {
  const legs: TripOption[] = []
  for (const plan of plans) {
    const pick = legPick(plan)
    if (!pick) break
    legs.push(pick)
  }
  return legs.length ? stitchLegs(legs) : undefined
}

/** The option of a stitched trip that belongs to the leg it ends with. */
export function ownOptionId(stitchedId: string): string {
  return stitchedId.split('+').at(-1)!
}
