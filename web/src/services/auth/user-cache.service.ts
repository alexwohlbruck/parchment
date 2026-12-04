/**
 * Unified cache management service
 * Handles clearing all cached data from localStorage and Pinia stores on sign out
 */

import { useIntegrationsStore } from '@/stores/integrations.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useCategoryStore } from '@/stores/place/category.store'
import { useSyncStore } from '@/stores/sync.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import { useCollectionKeysStore } from '@/stores/library/collection-keys.store'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useFriendKeyPinsStore } from '@/stores/friends/friend-key-pins.store'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'
import { useMapStylesStore } from '@/stores/map-style/map-styles.store'

/**
 * Clear all cached user data from localStorage and Pinia stores.
 * Call this on sign out or when user session becomes invalid.
 */
export function clearAllUserCaches() {
  const integrationsStore = useIntegrationsStore()
  const layersStore = useLayersStore()
  const categoryStore = useCategoryStore()
  const syncStore = useSyncStore()

  // Clear all store caches
  integrationsStore.clearCache()
  layersStore.clearCache()
  categoryStore.clearCache()
  // Un-replayed offline writes belong to the signed-out session.
  syncStore.clear()
  useEncryptedPointsStore().clear()
  useCollectionKeysStore().clear()
  // Resets the in-memory refs too; removing the keys alone lets useStorage write them back.
  useFriendsStore().clear()
  useFriendKeyPinsStore().clear()
  useSavedTripsStore().clear()
  useMapStylesStore().clear()
  
  // Clear any other localStorage keys that should be removed on sign out
  // Add additional keys here as needed
  const keysToRemove = [
    'parchment-user',
    'parchment-permissions',
    'parchment-subscription',
    'parchment-user-layers',
    'parchment-layer-groups',
    'integration-configurations',
    'available-integrations',
    'friends',
    'friend-invitations-incoming',
    'friend-invitations-outgoing',
    'vehicles',
    'map-styles',
    'recents-search-history',
    'recents-recent-places',
  ]
  
  keysToRemove.forEach(key => {
    try {
      localStorage.removeItem(key)
    } catch (e) {
      console.warn(`Failed to remove localStorage key: ${key}`, e)
    }
  })
}
