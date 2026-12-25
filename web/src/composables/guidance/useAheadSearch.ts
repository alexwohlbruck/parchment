import { computed, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAbortController } from '@/composables/useAbortController'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { routeAhead } from '@/lib/guidance/nav-route'
import { serverRouteMode } from '@/lib/directions/travel-mode'
import {
  fetchAlongRouteCategories,
  searchAhead,
  type AheadResult,
} from '@/services/guidance/route-search.service'
import type { AlongRouteCategories } from '@server/types/route-search.types'

/** Searches the route still ahead. */
export function useAheadSearch() {
  const guidance = useGuidanceStore()
  const { nextSignal } = useAbortController()
  const results = shallowRef<AheadResult[]>([])
  const loading = ref(false)
  const failed = ref(false)
  const { locale } = useI18n()
  const byMode = shallowRef<AlongRouteCategories | null>(null)
  const categories = computed(() => byMode.value?.[serverRouteMode(guidance.travelMode) ?? 'driving'] ?? [])

  watch(locale, async (language) => {
    byMode.value = await fetchAlongRouteCategories(language).catch(() => null)
  }, { immediate: true })

  async function search(params: { query?: string; categories?: string[] }) {
    const route = guidance.followed
    const s = guidance.progress?.puck.s ?? 0
    if (!route) return
    loading.value = true
    failed.value = false
    try {
      results.value = await searchAhead({
        route: routeAhead(route, s),
        mode: guidance.travelMode,
        ...params,
        signal: nextSignal(),
      })
    } catch (error) {
      if ((error as Error)?.name === 'CanceledError') return
      failed.value = true
      results.value = []
    } finally {
      loading.value = false
    }
  }

  return { categories, results, loading, failed, search }
}
