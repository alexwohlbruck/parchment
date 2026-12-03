/**
 * Directions results on the app's own timeline list, grouped by trip type:
 * the host's plan for the city its story is told in, when it has one
 * (`near`, see live-plan.ts), or else from Wicker Park to Cloud Gate in
 * Chicago, from the fixture.
 *
 * The plan, and the trip the reader points at, go to the host (`plan`,
 * `trip-focus`) for a map beside the list to draw. Hovering a row is the
 * app's own: the row asks the map service to show its trip, which marks it
 * selected in the directions store, and that selection is what is reported.
 * Leaving the list goes back to the recommended trip.
 */
import { defineAsyncComponent, h, onBeforeUnmount, shallowRef, watch } from 'vue'
import { useAppStore } from '@/stores/app.store'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { UnitSystem } from '@/types/map.types'
import type { TripsResponse } from '@/types/directions.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { sendToHost } from '../host'
import { groupByTripType } from '@/lib/directions/trip-groups'
import { chicagoTripOptions } from './fixtures/chicago-trip-options'
import { forMap, fromPlanner, hostCity, onLiveData, planCenter, recommended } from './live-plan'

const TripScheduleList = defineAsyncComponent(() => import('@/components/directions/TripScheduleList.vue'))
const DirectionsLoading = defineAsyncComponent(() => import('@/components/directions/DirectionsLoading.vue'))

/** Re-anchor the fixture this often, so its "Leave in" lines never run out. */
const REANCHOR_MS = 60_000
/**
 * The trip kinds the list shows, at most one group of each, in this order:
 * the ones that sell taking every mode at once. A walk of an hour does not.
 */
/** A plan the list can show well: several kinds of trip, transit among them. */
function goodDirections(plan: TripsResponse): boolean {
  return plan.trips.length >= 3 && plan.trips.some(t => t.segments.some(s => s.mode === 'transit'))
}

const KINDS: string[][] = [['transit', 'transitWalking'], ['transitBikeShare', 'transitBike'], ['driving'], ['cycling', 'bikeshare']]
const PER_KIND = [1, 1, 1, 1]

/**
 * The plan cut to what the showcase shows (KINDS), with the first trip of
 * the list as it is laid out marked recommended: what the list puts at the
 * top is what the map draws first.
 */
function trimmed(plan: TripsResponse): TripsResponse {
  const groups = groupByTripType(plan.trips)
  const kept: TripsResponse['trips'] = []
  KINDS.forEach((keys, i) => {
    const group = groups.find(g => keys.includes(g.key))
    if (group) kept.push(...group.trips.slice(0, PER_KIND[i]))
  })
  const trips = kept.length ? kept : plan.trips.slice(0, 4)
  const first = groupByTripType(trips)[0]?.trips[0]
  return { ...plan, trips: trips.map(t => ({ ...t, isRecommended: t === first })) }
}

export default {
  render: () => {
    // Trips in the US, in miles. Storage is in memory, so this stays here.
    useAppStore().unitSystem = UnitSystem.IMPERIAL
    const store = useDirectionsStore()
    const near = hostCity()

    const fixture = (anchorMs: number) => {
      // A depart-at search is a fixed plan: the list never re-plans it or
      // drops missed trips (useTripListAdvice). Within 20 minutes of now it
      // still reads as "leave in", not "leave at".
      store.departureTime = new Date(anchorMs).toISOString()
      return trimmed(chicagoTripOptions(anchorMs))
    }

    /** What the list shows; null while a live plan is on its way. */
    const trips = shallowRef<TripsResponse | null>(near ? null : fixture(Date.now()))

    function show(plan: TripsResponse, isLive: boolean, city: string) {
      // The list's own timing reads the store's departure time; a live plan
      // is fixed at the moment it was asked for, as the fixture is.
      if (isLive) store.departureTime = new Date(plan.request.departureTime ?? Date.now()).toISOString()
      trips.value = plan
      // In the store, so a hovered row's `showTripOnHover` has trips to pick
      // from: it marks the row's trip selected, which is what goes to the host.
      store.setTrips(plan)
      const first = recommended(plan)
      const [origin, destination] = plan.request.waypoints
      sendToHost({
        type: 'plan',
        plan: forMap(plan) as never,
        show: first ? [first.id] : [],
        live: isLive,
        city,
        origin: origin?.name ?? '',
        destination: destination?.name ?? '',
        center: planCenter(plan),
      })
    }

    // The host's plans for its city: shown as they come, and again if it
    // re-plans. Until then the list's own loading state; never another city.
    let settled = !near
    if (near) {
      onLiveData((plans) => {
        void fromPlanner(plans.directions, plans.pair).then((plan) => {
          if (!plan || !goodDirections(plan)) return
          settled = true
          show(trimmed(plan), plans.live, plans.city)
        })
      })
    } else {
      // After the host is listening: the entry renders before ComponentView
      // has said `ready`, and a plan sent first would go unheard.
      queueMicrotask(() => show(trips.value!, false, 'Chicago'))
    }

    // The app's directions service, which the list starts, clears the
    // store's trips whenever its inputs change and it has no waypoints to
    // plan between — as moving the fixture's departure time does. Put them back.
    watch(
      () => store.trips,
      current => {
        if (!current && trips.value) store.setTrips(trips.value)
      },
    )

    // What the reader is pointing at.
    watch(
      () => store.selectedTripId,
      id => {
        if (id && trips.value) sendToHost({ type: 'trip-focus', ids: [id] })
      },
    )
    const leave = () => {
      const first = trips.value && recommended(trips.value)
      if (first) store.setSelectedTripId(first.id)
    }

    return {
      setup() {
        const timer = setInterval(() => {
          if (!settled) return
          // Only its own fixture re-anchors; the host's plans are the host's.
          if (!near) trips.value = fixture(Date.now())
        }, REANCHOR_MS)

        onBeforeUnmount(() => {
          clearInterval(timer)
        })
        // Clicking a row would open the trip page and save a snapshot to the
        // server, so clicks stop here before they reach a row.
        return () =>
          h(
            'div',
            {
              onClickCapture: (e: MouseEvent) => e.stopPropagation(),
              onMouseleave: leave,
            },
            [
              trips.value
                ? h(TripScheduleList, { trips: trips.value, grouped: true })
                : h('div', { class: 'flex h-72 items-center justify-center' }, [h(DirectionsLoading)]),
            ],
          )
      },
    }
  },
} satisfies ShowcaseEntry
