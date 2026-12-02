import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { toast } from '@/lib/toast'
import { savedTripKey } from '@/lib/directions/saved-trip'
import { AppRoute } from '@/router'
import { snapshotTrip } from '@/services/directions/trip-snapshot.service'
import { useShareLink } from '@/composables/useShareLink'
import type { TripOption } from '@/types/directions.types'
import type { TripRequestQuery } from '@/types/saved-trip.types'

/**
 * Shares a trip as a link that opens it exactly as shown. The trip is
 * snapshotted when shared, so a departure picked on the board travels with it.
 */
export function useTripShare() {
  const route = useRoute()
  const router = useRouter()
  const { t } = useI18n()
  const { share } = useShareLink()
  const snapshots = new Map<string, string>()

  /** The token the page's own URL already carries is good for the trip it was opened with. */
  function remember(request: TripRequestQuery, trip: TripOption, pt: string) {
    snapshots.set(savedTripKey(request, trip), pt)
  }

  async function shareTrip(request: TripRequestQuery, trip: TripOption, title?: string) {
    const key = savedTripKey(request, trip)
    let pt = snapshots.get(key)
    if (!pt) {
      try {
        pt = await snapshotTrip(request, trip)
      } catch (error) {
        toast.error(t('directions.tripPage.shareFailed'), { cause: error })
        return
      }
      snapshots.set(key, pt)
    }
    const location = { name: AppRoute.TRIP, params: { id: trip.id }, query: { ...request, pt } }
    if (route.name === AppRoute.TRIP && route.params.id === trip.id) {
      router.replace(location).catch(() => {})
    }
    await share(new URL(router.resolve(location).href, window.location.origin).toString(), title)
  }

  return { shareTrip, remember }
}
