import { computed, onMounted, ref, type Ref } from 'vue'
import { useConnectivity } from '@/composables/useConnectivity'

/** Loads a library list on mount and on reconnect, and says which state to show for it. */
export function useLibraryList(items: Ref<readonly unknown[]>, fetch: () => Promise<unknown>) {
  const { isOffline, onReconnected } = useConnectivity()
  const fetching = ref(true)

  async function load() {
    fetching.value = true
    await fetch()
    fetching.value = false
  }

  onMounted(load)
  // An empty list while offline usually just means the fetch never ran.
  onReconnected(load)

  const showEmptyState = computed(() => !fetching.value && items.value.length === 0)
  // A cache-less offline launch has nothing to show; that is offline, not "nothing yet".
  const showOffline = computed(() => showEmptyState.value && isOffline.value)
  const loading = computed(() => fetching.value && items.value.length === 0)

  return { load, loading, showEmptyState, showOffline }
}
