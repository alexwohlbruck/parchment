import axios from 'axios'
import { watch } from 'vue'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import {
  legPick,
  legTiming,
  ownOptionId,
  stretchResponse,
  stretchStart,
  type LegPlan,
  type LegTiming,
} from '@/lib/directions/leg-plan'
import type { CarriedVehicle } from '@server/types/trip.types'
import type { TripsResponse } from '@/types/directions.types'
import type { Waypoint } from '@/types/map.types'

export interface LegRequest {
  waypoints: Waypoint[]
  timing: LegTiming
  /** Undefined on the first leg; on later ones, what the rider still holds. */
  heldVehicle: CarriedVehicle | null | undefined
}

interface LegPlannerDeps {
  /** Identifies a leg's inputs other than its timing, so an unchanged leg isn't planned twice. */
  legKey: (waypoints: Waypoint[]) => string
  fetchLeg: (leg: LegRequest, signal: AbortSignal, fresh: boolean) => Promise<TripsResponse>
}

const waitingPlan = (status: 'waiting' | 'pending'): LegPlan =>
  ({ key: '', status, response: null, pickId: null })

/**
 * Plans a trip with stops in between one leg at a time, and lists the
 * active leg's options as the trips the directions views show.
 */
export function createLegPlanner({ legKey, fetchLeg }: LegPlannerDeps) {
  const store = useDirectionsStore()
  const controllers = new Map<number, AbortController>()
  let waypoints: Waypoint[] = []
  /** What the listed trips were built from, so a leg finishing elsewhere doesn't redraw them. */
  let shown = ''

  function abort(index: number) {
    controllers.get(index)?.abort()
    controllers.delete(index)
  }

  function abortAll() {
    for (const index of [...controllers.keys()]) abort(index)
  }

  /** Brings every leg up to date with the inputs, planning those whose inputs changed. */
  function plan(validWaypoints: Waypoint[], { fresh = false } = {}) {
    waypoints = validWaypoints
    const count = waypoints.length - 1
    // Stops added or removed renumber the legs, so leg-indexed choices no longer apply.
    if (store.legPlans.length && store.legPlans.length !== count) {
      store.activeLeg = 0
      store.leavingNow = []
    }
    const plans = store.legPlans.slice(0, count)
    for (let index = count; index < store.legPlans.length; index++) abort(index)

    const constraints = waypoints.map(wp => wp.timeConstraint)
    for (let index = 0; index < count; index++) {
      const previous = plans[index - 1]
      const timing = legTiming(index, constraints, {
        departureTime: store.departureTime,
        previousArrival: legPick(previous) ? new Date(legPick(previous)!.endTime) : null,
        previousPending: previous?.status === 'loading' || previous?.status === 'pending',
        leavingNow: store.leavingNow.includes(index),
      })

      if (typeof timing === 'string') {
        abort(index)
        plans[index] = waitingPlan(timing)
        continue
      }

      const pair = waypoints.slice(index, index + 2)
      const heldVehicle = index === 0 ? undefined : (legPick(previous)?.vehicleInHand ?? null)
      const key = JSON.stringify([legKey(pair), timing, heldVehicle ?? null])
      const current = plans[index]
      // A failed leg is tried again on a refresh, not on every pass: each failure triggers one.
      if (!fresh && current?.key === key) continue

      abort(index)
      plans[index] = { key, status: 'loading', response: null, pickId: null }
      void planLeg(index, key, { waypoints: pair, timing, heldVehicle }, fresh)
    }

    store.setLegPlans(plans)
    show()
  }

  async function planLeg(index: number, key: string, leg: LegRequest, fresh: boolean) {
    const controller = new AbortController()
    controllers.set(index, controller)
    let next: LegPlan
    try {
      const response = await fetchLeg(leg, controller.signal, fresh)
      const recommended = response.trips.find(trip => trip.isRecommended) ?? response.trips[0]
      next = recommended
        ? { key, status: 'ready', response, pickId: recommended.id }
        : { key, status: 'failed', response: null, pickId: null }
    } catch (error) {
      if (axios.isCancel(error)) return
      console.error(`Failed to plan leg ${index + 1}:`, error)
      next = { key, status: 'failed', response: null, pickId: null }
    } finally {
      if (controllers.get(index) === controller) controllers.delete(index)
    }

    if (store.legPlans[index]?.key !== key) return
    const plans = [...store.legPlans]
    plans[index] = next
    store.setLegPlans(plans)
    // Legs after this one may start from when it arrives.
    plan(waypoints)
  }

  /** Lists the active leg's options, each carrying on from the legs chosen before it. */
  function show() {
    const plans = store.legPlans
    const active = Math.min(store.activeLeg, plans.length - 1)
    const status = plans[active]?.status
    store.setLoading(status === 'loading' || status === 'pending')

    const start = stretchStart(plans, active, store.leavingNow)
    const inputs = status === 'ready'
      ? JSON.stringify([active, plans.slice(start, active + 1).map(leg => [leg.key, leg.pickId])])
      : ''
    if (inputs && inputs === shown && store.trips) return
    shown = inputs

    const stretch = inputs ? stretchResponse(plans, start, active) : null
    if (!stretch) {
      store.unsetTrips()
      return
    }
    store.setTrips(stretch)
    const pickId = plans[active].pickId
    const picked = stretch.trips.find(trip => ownOptionId(trip.id) === pickId)
    if (picked) store.setSelectedTripId(picked.id)
  }

  /**
   * Takes a listed option for the active leg.
   *
   * Returns true when that moves the rider on to choosing the next leg,
   * false when there is nothing more to choose and the trip should open.
   */
  function choose(stitchedId: string): boolean {
    const active = store.activeLeg
    const plans = [...store.legPlans]
    const current = plans[active]
    if (!current?.response) return false

    plans[active] = { ...current, pickId: ownOptionId(stitchedId) }
    store.setLegPlans(plans)
    plan(waypoints)

    const next = store.legPlans[active + 1]
    if (!next || next.status === 'waiting') return false
    store.activeLeg = active + 1
    show()
    return true
  }

  /** The rider is at the stop starting this leg and sets off now. Re-planned by the watcher on `leavingNow`. */
  function leaveNow(leg: number) {
    store.activeLeg = leg
    if (!store.leavingNow.includes(leg)) store.leavingNow = [...store.leavingNow, leg]
  }

  function clear() {
    abortAll()
    waypoints = []
    shown = ''
    store.clearLegs()
  }

  watch(() => store.activeLeg, () => {
    if (store.legPlans.length) show()
  })

  return { plan, choose, leaveNow, clear }
}
