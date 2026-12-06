import { computed, onBeforeUnmount, ref, toValue, watch, type MaybeRefOrGetter } from 'vue'
import dayjs from 'dayjs'
import relativeTime from 'dayjs/plugin/relativeTime'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { fetchPlaceVisitHistory } from '@/services/timeline.service'
import type { Place } from '@/types/place.types'
import type { PlaceVisitHistory } from '@server/types/location-history.types'

dayjs.extend(relativeTime)

/** The rider's visits to a place, refetched whenever the place or the history integration changes. */
export function usePlaceVisitHistory(
  place: MaybeRefOrGetter<Partial<Place>>,
  { recentLimit, initiallyLoading = false }: { recentLimit?: number; initiallyLoading?: boolean } = {},
) {
  const integrationsStore = useIntegrationsStore()

  const data = ref<PlaceVisitHistory | null>(null)
  const loading = ref(initiallyLoading)
  let activeController: AbortController | null = null

  const geometry = computed(() => toValue(place).geometry?.value ?? null)
  const coord = computed(() => geometry.value?.center ?? null)

  watch(
    [coord, () => integrationsStore.isLocationHistoryActive],
    ([c, active]) => {
      activeController?.abort()
      data.value = null
      if (!active || !c) return

      const controller = new AbortController()
      activeController = controller
      loading.value = true
      const b = geometry.value?.bounds
      fetchPlaceVisitHistory({
        lat: c.lat,
        lng: c.lng,
        bounds: b ? { minLat: b.minLat, minLng: b.minLng, maxLat: b.maxLat, maxLng: b.maxLng } : undefined,
        recentLimit,
        signal: controller.signal,
      })
        .then(result => {
          if (controller === activeController) data.value = result
        })
        .catch(() => {})
        .finally(() => {
          if (controller === activeController) loading.value = false
        })
    },
    { immediate: true },
  )

  onBeforeUnmount(() => activeController?.abort())

  const lastVisitLabel = computed(() => {
    const v = data.value?.lastVisit
    return v ? dayjs(v).fromNow() : null
  })

  const firstVisitLabel = computed(() => {
    const v = data.value?.firstVisit
    return v ? dayjs(v).format('MMM YYYY') : null
  })

  const totalDurationLabel = computed(() => {
    const sec = data.value?.totalDuration ?? 0
    if (sec < 3600) return `${Math.round(sec / 60)} min`
    const hours = Math.round(sec / 3600)
    if (hours < 48) return `${hours} hr`
    return `${Math.round(hours / 24)} days`
  })

  return { data, loading, lastVisitLabel, firstVisitLabel, totalDurationLabel }
}
