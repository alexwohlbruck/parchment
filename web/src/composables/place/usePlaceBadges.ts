import { computed } from 'vue'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { getBookmarkPlaceId } from '@/lib/place/place-route'
import { savedPlaceBadges } from '@/lib/library/collection-display'
import type { Bookmark } from '@/types/library.types'
import type { IconBadge } from '@/types/app.types'

/** The collection badges a place's icon wears, looked up by place id or bookmark. */
export function usePlaceBadges() {
  const bookmarksStore = useBookmarksStore()
  const collectionsStore = useCollectionsStore()

  const bookmarksByPlaceId = computed(
    () => new Map(bookmarksStore.bookmarks.map(b => [getBookmarkPlaceId(b), b] as const)),
  )
  const collectionsById = computed(
    () => new Map(collectionsStore.collections.map(c => [c.id, c] as const)),
  )

  const forBookmark = (bookmark: Bookmark, exceptCollectionId?: string): IconBadge[] =>
    savedPlaceBadges(bookmark, collectionsById.value, exceptCollectionId)

  const forPlace = (placeId: string | null | undefined, exceptCollectionId?: string): IconBadge[] => {
    const bookmark = placeId ? bookmarksByPlaceId.value.get(placeId) : undefined
    return bookmark ? forBookmark(bookmark, exceptCollectionId) : []
  }

  return { forPlace, forBookmark }
}
