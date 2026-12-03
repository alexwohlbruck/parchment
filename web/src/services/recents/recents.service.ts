import {
  recentPlaceIdentity,
  recentSearchIdentity,
  type RecentPlaceEntry,
  type RecentSearchEntry,
} from '@/lib/recents/recent-entries'
import { createRecentsStore } from './recents-blob.service'

/**
 * Recent searches. Keeps the historical `search-history` blob type so existing
 * synced blobs and the K_m rotation orchestrator keep working unchanged.
 */
export const recentSearches = createRecentsStore<RecentSearchEntry>({
  blobType: 'search-history',
  maxEntries: 100,
  identityOf: recentSearchIdentity,
})

/** Recently-viewed places. */
export const recentPlaces = createRecentsStore<RecentPlaceEntry>({
  blobType: 'recent-places',
  maxEntries: 100,
  identityOf: recentPlaceIdentity,
})
