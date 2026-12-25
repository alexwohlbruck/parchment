import { nextTick } from 'vue'
import { getActivePinia } from 'pinia'
import type { AccountScope } from '@/types/account-scope.types'
import { deleteVaultKeys } from '@/services/storage/local-vault.service'
import { forgetRessel } from '@/services/offline/ressel-module.service'
import { authAccountScope } from '@/stores/auth.store'
import { integrationsAccountScope } from '@/stores/integrations.store'
import { layersAccountScope } from '@/stores/layers/layers.store'
import { categoryAccountScope } from '@/stores/place/category.store'
import { mangroveAccountScope } from '@/stores/place/mangrove.store'
import { syncAccountScope } from '@/stores/sync.store'
import { historyAccountScope } from '@/stores/history.store'
import { timelineAccountScope } from '@/stores/timeline.store'
import { vehiclesAccountScope } from '@/stores/vehicles.store'
import { recentsAccountScope } from '@/stores/recents.store'
import { bookmarksAccountScope } from '@/stores/library/bookmarks.store'
import { collectionsAccountScope } from '@/stores/library/collections.store'
import { encryptedPointsAccountScope } from '@/stores/library/private-points.store'
import { collectionKeysAccountScope } from '@/stores/library/collection-keys.store'
import { routesAccountScope } from '@/stores/library/routes.store'
import { canvasesAccountScope } from '@/stores/library/canvases.store'
import { savedTripsAccountScope } from '@/stores/library/saved-trips.store'
import { friendsAccountScope } from '@/stores/friends/friends.store'
import { devicesAccountScope } from '@/stores/devices/devices.store'
import { locationSettingsAccountScope } from '@/stores/friends/location-settings.store'
import { friendKeyPinsAccountScope } from '@/stores/friends/friend-key-pins.store'
import { blocksAccountScope } from '@/stores/moderation/blocks.store'

/**
 * Everything the web keeps for an account. Device-level state (device id, theme, server, settings) stays out.
 *
 * A function, not a module-level array: these stores import, through auth, this module back, so in a bundle where
 * this module is evaluated before a store finishes (the embed build), reading the scopes at load throws
 * "Cannot access … before initialization" and nothing mounts. Read them only when signing out.
 */
export function accountScopes(): readonly AccountScope[] {
  return [
    authAccountScope,
    integrationsAccountScope,
    layersAccountScope,
    categoryAccountScope,
    mangroveAccountScope,
    syncAccountScope,
    historyAccountScope,
    timelineAccountScope,
    vehiclesAccountScope,
    recentsAccountScope,
    bookmarksAccountScope,
    collectionsAccountScope,
    encryptedPointsAccountScope,
    collectionKeysAccountScope,
    routesAccountScope,
    canvasesAccountScope,
    savedTripsAccountScope,
    friendsAccountScope,
    devicesAccountScope,
    locationSettingsAccountScope,
    friendKeyPinsAccountScope,
    blocksAccountScope,
    { storageKeys: ['onboarding-step'] },
  ]
}

function isStoreCreated(storeId: string): boolean {
  return !!getActivePinia()?.state.value[storeId]
}

/** Wipe the signed-out account's data from memory and browser storage. */
export async function clearAllUserCaches(): Promise<void> {
  const scopes = accountScopes()
  for (const scope of scopes) {
    if (!scope.clear || (scope.storeId && !isStoreCreated(scope.storeId))) continue
    try {
      scope.clear()
    } catch (error) {
      console.warn('[sign-out] failed to clear', scope.storeId, error)
    }
  }
  // useStorage writes the cleared defaults back on the next tick; remove the keys after that.
  await nextTick()
  for (const key of scopes.flatMap(scope => scope.storageKeys ?? [])) {
    try {
      localStorage.removeItem(key)
    } catch (error) {
      console.warn(`[sign-out] failed to remove ${key}`, error)
    }
  }
  await deleteVaultKeys()
  await forgetRessel()
}
