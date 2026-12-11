import { computed } from 'vue'
import { useOfflineStore } from '@/stores/offline.store'
import { useAskStore } from '@/stores/ask.store'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useSyncStore } from '@/stores/sync.store'
import { regionPercent } from '@/lib/offline/region-percent'
import {
  askStatus,
  libraryStatus,
  lookoutStatus,
  offlineMapsStatus,
  type LibraryQueueTile,
} from '@/lib/dashboard/tile-status'

/** The ongoing work each dashboard tile reports, from the stores that already track it. */
export function useTileStatuses() {
  const offlineStore = useOfflineStore()
  const askStore = useAskStore()
  const friendsStore = useFriendsStore()
  const syncStore = useSyncStore()

  const offlineMaps = computed(() =>
    offlineMapsStatus(
      offlineStore.regions.map(region => ({
        status: region.status,
        percent: regionPercent(region),
        total: region.total,
        failed: region.failed,
      })),
    ),
  )
  const ask = computed(() => askStatus({ running: askStore.isRunning, unseen: askStore.unseen }))
  const lookout = computed(() => lookoutStatus({ invitations: friendsStore.pendingIncomingCount }))
  const library = (tile: LibraryQueueTile) => libraryStatus(syncStore.queue, tile)

  return { offlineMaps, ask, lookout, library }
}
