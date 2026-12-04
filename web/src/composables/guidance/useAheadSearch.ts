import { ref, shallowRef } from 'vue'
import { useAbortController } from '@/composables/useAbortController'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { routeAhead } from '@/lib/guidance/nav-route'
import { searchAhead, type AheadResult } from '@/services/guidance/route-search.service'

/** Searches the route still ahead. */
export function useAheadSearch() {
  const guidance = useGuidanceStore()
  const { nextSignal } = useAbortController()
  const results = shallowRef<AheadResult[]>([])
  const loading = ref(false)
  const failed = ref(false)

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

  return { results, loading, failed, search }
}
