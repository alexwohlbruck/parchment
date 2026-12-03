/**
 * Transit Focus Store
 *
 * The one answer to "is the map showing a particular piece of transit,
 * and which vehicles belong to it" — asked by the vehicle layer and by
 * the network dim, answered by whichever page owns the map.
 *
 * Two pages can own it: the route panel, which lifts one line out of the
 * network, and an open itinerary, which rides several. They differ in
 * what they highlight; they agree on how vehicles read, which is why that
 * part lives here rather than in either of them.
 *
 * The route panel wins a tie. Opening a line from inside a trip is a
 * deliberate narrowing, and the narrower view is the one the rider asked
 * for.
 */

import { computed } from 'vue'
import { defineStore } from 'pinia'
import { useRouteDetailStore } from '@/stores/transit/transit-route.store'
import { useTripFocusStore } from '@/stores/transit/trip-focus.store'
import type { FocusedStop } from '@/lib/transit/transit-focus'
import type { TransitVehiclePosition } from '@/types/trip.types'

export type TransitFocusSource = 'route' | 'trip'

/**
 * What the transit network should be doing behind whatever is on top of it.
 *
 * `hidden` is for a trip that rides no transit at all: the ribbons are not
 * context for a walking or driving line, just clutter beside it. A trip
 * that does ride transit gets `dimmed`, because there the surrounding
 * network is what makes the next transfer legible.
 */
export type TransitNetworkMode = 'normal' | 'dimmed' | 'hidden'

const NO_IDS: ReadonlySet<string> = new Set()
const NO_VEHICLES: ReadonlyMap<string, TransitVehiclePosition> = new Map()

export const useTransitFocusStore = defineStore('transit-focus', () => {
  const routeDetail = useRouteDetailStore()
  const tripFocus = useTripFocusStore()

  const source = computed<TransitFocusSource | null>(() =>
    routeDetail.isActive ? 'route' : tripFocus.isActive ? 'trip' : null,
  )

  const isActive = computed(() => source.value !== null)

  const networkMode = computed<TransitNetworkMode>(() => {
    // The route panel runs its own isolation over the same layers.
    if (routeDetail.isActive) return 'normal'
    if (!tripFocus.hasFocusedTrip) return 'normal'
    return tripFocus.isActive ? 'dimmed' : 'hidden'
  })

  /** Where the vehicles on screen come from. Each owner polls its own
   *  routes, so neither has to care about the viewport. */
  const vehicles = computed<ReadonlyMap<string, TransitVehiclePosition>>(() => {
    if (source.value === 'route') return routeDetail.vehicles
    if (source.value === 'trip') return tripFocus.vehicles
    return NO_VEHICLES
  })

  /** Vehicles allowed on the map at all. */
  const visibleVehicleIds = computed<ReadonlySet<string>>(() => {
    if (source.value === 'route') return routeDetail.directionFilteredVehicleIds
    if (source.value === 'trip') return tripFocus.visibleVehicleIds
    return NO_IDS
  })

  /**
   * The vehicles that are the rider's. Non-empty means every other
   * visible vehicle renders dimmed; empty means none of them do — a page
   * that cannot say which train is yours must not fade the others behind
   * a guess.
   */
  const emphasizedVehicleIds = computed<ReadonlySet<string>>(() => {
    if (source.value === 'route') {
      return routeDetail.selectedVehicleId
        ? new Set([routeDetail.selectedVehicleId])
        : NO_IDS
    }
    if (source.value === 'trip') return tripFocus.emphasizedVehicleIds
    return NO_IDS
  })

  /**
   * Stops the focused transit calls at, so the vehicle animation can
   * constrain a run to the stop it is next due at rather than free-run it
   * along the shape. A trip contributes every leg's stops; ids are
   * feed-local on both sides, and a lookup is by id, so the union is safe.
   */
  const focusedStops = computed<FocusedStop[]>(() => {
    if (source.value === 'route') {
      return (routeDetail.activeRoute?.stops ?? []).map((s) => ({
        stopId: s.stopId,
        name: s.stopName,
        lat: s.lat,
        lng: s.lng,
      }))
    }
    if (source.value === 'trip') return tripFocus.legs.flatMap((leg) => leg.stops)
    return []
  })

  /** The route panel's own route data is the authority on a line's mode;
   *  the vehicle feed's enrichment cache can be stale about it. */
  const routeTypeOverride = computed(() =>
    source.value === 'route' ? routeDetail.activeRoute?.routeType ?? undefined : undefined,
  )

  /** Route detail alone owns a selection the rider can change. */
  function selectVehicle(vehicleId: string | null) {
    if (source.value === 'route') routeDetail.selectVehicle(vehicleId)
  }

  return {
    source,
    isActive,
    networkMode,
    vehicles,
    visibleVehicleIds,
    emphasizedVehicleIds,
    focusedStops,
    routeTypeOverride,
    selectVehicle,
  }
})
