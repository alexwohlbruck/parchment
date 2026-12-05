import { useRouter } from 'vue-router'
import {
  serializeDirectionsQuery,
  shareableWaypointId,
} from '@/lib/directions/directions-url'
import { tripSignature } from '@/lib/directions/trip-signature'
import { snapshotTrip } from '@/services/directions/trip-snapshot.service'
import { useDirectionsService } from '@/services/directions/directions.service'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import type { TripOption, TripsResponse } from '@/types/directions.types'

/**
 * Opening a suggestion from any of the result views.
 *
 * `request` is a getter so the caller can pass a prop without it going stale.
 */
export function useOpenTrip(request: () => TripsResponse['request']) {
  const router = useRouter()
  const directionsStore = useDirectionsStore()
  const directionsService = useDirectionsService()

  function openTrip(trip: TripOption) {
    // On a trip with stops, choosing a leg moves on to the next one while there is one to choose.
    if (directionsStore.legPlans.length && directionsService.chooseLegOption(trip.id)) return

    // The trip URL carries the full planning inputs (same wp/mode/sort/depart
    // format as the directions URL) plus the trip's stable signature, so a
    // refresh or a shared link can re-plan and find this same trip again.
    const query = {
      ...serializeDirectionsQuery({
        waypoints: request().waypoints.map(wp => ({
          lat: wp.coordinate.lat,
          lng: wp.coordinate.lng,
          label: wp.name || undefined,
          id: shareableWaypointId(wp.place),
        })),
        mode: directionsStore.selectedMode,
        sort: directionsStore.sortPreference || undefined,
        depart: directionsStore.departureTime || undefined,
      }),
      sig: tripSignature(trip.segments),
    }
    router.push({ name: 'trip', params: { id: trip.id }, query })

    // Persist a server-side snapshot in the background and slip its token
    // into the URL — the snapshot makes refresh and cross-device shares
    // exact, independent of schedule drift. Best-effort: the sig/re-plan
    // path still recovers the trip if this fails.
    snapshotTrip(query, trip)
      .then(pt => router.replace({ name: 'trip', params: { id: trip.id }, query: { ...query, pt } }))
      .catch(() => {})
  }

  return { openTrip }
}
