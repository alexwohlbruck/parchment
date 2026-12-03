import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { toast } from '@/lib/toast'
import { AppRoute } from '@/router/app-route'
import { savedTripKey } from '@/lib/directions/saved-trip'
import { snapshotTrip } from '@/services/directions/trip-snapshot.service'
import { useShareLink } from '@/composables/useShareLink'
import type { TripOption } from '@/types/directions.types'
import type { TripRequestQuery } from '@/types/saved-trip.types'

interface SharedTrip {
  request: TripRequestQuery
  trip: TripOption
  title: string
}

/**
 * Shares a trip as a link that opens it exactly as shown, departure included.
 * The link is prepared while the trip is on screen, because Safari only opens
 * the share sheet when it is called straight from the tap.
 */
export function useTripShare(source: () => SharedTrip | undefined) {
  const route = useRoute()
  const router = useRouter()
  const { t } = useI18n()
  const { share } = useShareLink()
  const link = ref<{ key: string; url: string }>()
  const keyOf = (shared: SharedTrip) => savedTripKey(shared.request, shared.trip)

  function tripLink(request: TripRequestQuery, trip: TripOption, pt: string) {
    const location = { name: AppRoute.TRIP, params: { id: trip.id }, query: { ...request, pt } }
    if (route.name === AppRoute.TRIP && route.params.id === trip.id && route.query.pt !== pt) {
      router.replace(location).catch(() => {})
    }
    return new URL(router.resolve(location).href, window.location.origin).toString()
  }

  async function linkFor(shared: SharedTrip) {
    const pt = await snapshotTrip(shared.request, shared.trip)
    const url = tripLink(shared.request, shared.trip, pt)
    const key = keyOf(shared)
    const current = source()
    if (current && keyOf(current) === key) link.value = { key, url }
    return url
  }

  /** Gets the link ready ahead of the tap. */
  function prepare() {
    const shared = source()
    if (shared && link.value?.key !== keyOf(shared)) linkFor(shared).catch(() => {})
  }

  async function shareTrip() {
    const shared = source()
    if (!shared) return
    const ready = link.value
    if (ready && ready.key === keyOf(shared)) return share(ready.url, shared.title)
    try {
      await share(await linkFor(shared), shared.title)
    } catch (error) {
      toast.error(t('directions.tripPage.shareFailed'), { cause: error })
    }
  }

  return { shareTrip, prepare }
}
