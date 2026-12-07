import { defineStore } from 'pinia'
import { computed, ref, shallowRef, watch } from 'vue'
import { useStorage } from '@vueuse/core'
import type { Collection, Bookmark } from '@/types/library.types'
import { isOfflineId } from '@/lib/sync/offline-id'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import { pointAsBookmark } from '@/lib/library/collection-points'
import { persistableCollection } from '@/lib/library/collection-persistence'
import type { AccountScope } from '@/types/account-scope.types'

interface NormalizedCollection extends Omit<Collection, 'places'> {
  bookmarkIds?: string[]
}

// TODO: Use pinia-orm to normalize collections and bookmarks data

export const useCollectionsStore = defineStore('collections', () => {
  const collections = useStorage<NormalizedCollection[]>('collections', [], undefined, {
    serializer: {
      read: (raw: string) => JSON.parse(raw) as NormalizedCollection[],
      write: (list: NormalizedCollection[]) =>
        JSON.stringify(list.map(c => persistableCollection(c as Collection))),
    },
  })

  // Per-device: id of the most recent collection the user saved a bookmark
  // to. Drives the bookmark button's default target (tooltip / icon / color)
  // and the clock badge in the collection picker. `null` when the user has
  // never saved on this device — the picker opens instead of one-tap save.
  const lastSavedCollectionId = useStorage<string | null>(
    'last-saved-collection-id',
    null,
  )

  function setLastSavedCollectionId(id: string | null) {
    lastSavedCollectionId.value = id
  }

  /** The collection whose page is open, which the map draws in full. */
  const openCollectionId = ref<string | null>(null)

  /** Place types the open collection is narrowed to, by `placeTypeKey`. */
  const placeTypeFilter = ref<string[]>([])
  watch(openCollectionId, () => {
    placeTypeFilter.value = []
  })

  const getCollectionById = computed(() => {
    return (id: string) => {
      const collection = collections.value.find(
        collection => collection.id === id,
      )
      if (!collection) return undefined

      const result = { ...collection } as Collection & {
        bookmarks?: Bookmark[]
      }

      // Hydrate the bookmarks from both sides of the relation. A
      // collection whose contents were never opened has no `bookmarkIds`,
      // but the bookmarks themselves know what they belong to — offline
      // that's the only way its places can be listed at all. Ordering
      // follows `bookmarkIds` (the server's order) with anything known
      // only from the bookmark side appended.
      const bookmarksStore = useBookmarksStore()
      const ordered = (collection.bookmarkIds ?? [])
        .map(bookmarkId =>
          bookmarksStore.bookmarks.find(bm => bm.id === bookmarkId),
        )
        .filter((bookmark): bookmark is Bookmark => bookmark !== undefined)

      const seen = new Set(ordered.map(bookmark => bookmark.id))
      const fromBookmarks = bookmarksStore.bookmarks.filter(
        bookmark =>
          !seen.has(bookmark.id) &&
          bookmark.collectionIds?.includes(collection.id),
      )

      if (ordered.length > 0 || fromBookmarks.length > 0) {
        result.bookmarks = [...ordered, ...fromBookmarks]
      }

      return result
    }
  })

  // Normalize a collection when storing it
  function normalizeCollection(
    collection: Collection & { bookmarks?: Bookmark[] },
  ): NormalizedCollection {
    const { bookmarks, ...collectionData } = collection
    const normalizedCollection: NormalizedCollection = { ...collectionData }

    if (bookmarks && bookmarks.length > 0) {
      normalizedCollection.bookmarkIds = bookmarks.map(bookmark => bookmark.id)

      const bookmarksStore = useBookmarksStore()
      bookmarks.forEach(bookmark => {
        const existingBookmark = bookmarksStore.bookmarks.find(
          bm => bm.id === bookmark.id,
        )
        if (!existingBookmark) {
          bookmarksStore.addBookmark(bookmark)
        } else {
          bookmarksStore.updateBookmark(bookmark.id, bookmark)
        }
      })
    }

    return normalizedCollection
  }

  function setCollections(
    newCollections: (Collection & { bookmarks?: Bookmark[] })[],
  ) {
    // Carry offline-created bookmark links over the refresh: the server
    // can't return what its queue hasn't received yet.
    const previousById = new Map(collections.value.map(c => [c.id, c]))
    const normalizedCollections = newCollections.map(collection => {
      const normalized = normalizeCollection(collection)
      const offlineIds =
        previousById
          .get(normalized.id)
          ?.bookmarkIds?.filter(
            id => isOfflineId(id) && !normalized.bookmarkIds?.includes(id),
          ) ?? []
      if (offlineIds.length > 0) {
        normalized.bookmarkIds = [
          ...(normalized.bookmarkIds ?? []),
          ...offlineIds,
        ]
      }
      return normalized
    })
    collections.value = normalizedCollections
  }

  /** Swap an offline temp bookmark id for its server id everywhere. */
  function remapBookmarkId(oldId: string, newId: string) {
    if (oldId === newId) return
    collections.value.forEach(collection => {
      if (!collection.bookmarkIds?.includes(oldId)) return
      collection.bookmarkIds = collection.bookmarkIds.map(id =>
        id === oldId ? newId : id,
      )
    })
  }

  // Add or update a collection
  function updateCollection(
    collection: Collection & { bookmarks?: Bookmark[] }, // Renamed param for clarity
  ) {
    const normalizedCollection = normalizeCollection(collection)
    const index = collections.value.findIndex(c => c.id === collection.id)

    if (index !== -1) {
      if (!('archivedAt' in collection)) {
        normalizedCollection.archivedAt = collections.value[index].archivedAt
      }
      collections.value[index] = normalizedCollection
    } else {
      collections.value.push(normalizedCollection)
    }
  }

  function setArchivedAt(id: string, archivedAt: string | null) {
    const collection = collections.value.find(c => c.id === id)
    if (collection) collection.archivedAt = archivedAt
    if (archivedAt && lastSavedCollectionId.value === id) {
      lastSavedCollectionId.value = null
    }
  }

  function removeBookmarkFromCollections(bookmarkId: string) {
    collections.value.forEach(collection => {
      if (collection.bookmarkIds?.includes(bookmarkId)) {
        collection.bookmarkIds = collection.bookmarkIds.filter(
          id => id !== bookmarkId,
        )
      }
    })
  }

  function removeCollection(id: string) {
    collections.value = collections.value.filter(c => c.id !== id)
    // A deleted collection can't be the "last saved to" target anymore;
    // clear the pointer so the button falls back to opening the picker.
    if (lastSavedCollectionId.value === id) {
      lastSavedCollectionId.value = null
    }
  }

  function addBookmarkToCollection(collectionId: string, bookmark: Bookmark) {
    const collection = collections.value.find(c => c.id === collectionId)
    if (collection) {
      if (!collection.bookmarkIds) {
        collection.bookmarkIds = []
      }
      collection.bookmarkIds.push(bookmark.id)

      const bookmarksStore = useBookmarksStore()
      const existingBookmark = bookmarksStore.bookmarks.find(
        bm => bm.id === bookmark.id,
      )
      if (!existingBookmark) {
        bookmarksStore.addBookmark(bookmark)
      } else {
        bookmarksStore.updateBookmark(bookmark.id, bookmark)
      }
    }
  }

  /** File `bookmark` under exactly `collectionIds`, and nowhere else. */
  function setBookmarkCollections(bookmark: Bookmark, collectionIds: string[]) {
    collections.value.forEach(collection => {
      const filed = collection.bookmarkIds?.includes(bookmark.id) ?? false
      const wanted = collectionIds.includes(collection.id)
      if (wanted && !filed) addBookmarkToCollection(collection.id, bookmark)
      if (!wanted && filed) removeBookmarkFromSingleCollection(collection.id, bookmark.id)
    })
  }

  function removeBookmarkFromSingleCollection(
    collectionId: string,
    bookmarkId: string,
  ) {
    const collection = collections.value.find(c => c.id === collectionId)
    if (collection && collection.bookmarkIds) {
      collection.bookmarkIds = collection.bookmarkIds.filter(
        id => id !== bookmarkId,
      )
    }
  }

  /**
   * Which collections a bookmark belongs to, from local state alone.
   *
   * Both sides of the relation are stored — `collection.bookmarkIds` and
   * `bookmark.collectionIds` — and neither is complete on its own: a
   * collection whose contents were never opened has no `bookmarkIds`, and a
   * bookmark row from a single-bookmark response has no `collectionIds`.
   * Union them, and keep only ids we actually hold a collection for.
   */
  function getCollectionIdsForBookmark(bookmarkId: string): string[] {
    const fromCollections = collections.value
      .filter(c => c.bookmarkIds?.includes(bookmarkId))
      .map(c => c.id)

    const bookmarksStore = useBookmarksStore()
    const fromBookmark =
      bookmarksStore.getBookmarkById(bookmarkId)?.collectionIds ?? []

    const known = new Set(collections.value.map(c => c.id))
    return [...new Set([...fromCollections, ...fromBookmark])].filter(id =>
      known.has(id),
    )
  }

  /** Set a bookmark's collection membership, syncing both sides of the relation. */
  function updateBookmarkCollections(
    bookmarkId: string,
    newCollectionIds: string[],
  ) {
    collections.value.forEach(collection => {
      const shouldContain = newCollectionIds.includes(collection.id)
      const contains = collection.bookmarkIds?.includes(bookmarkId) ?? false
      if (shouldContain && !contains) {
        collection.bookmarkIds = [...(collection.bookmarkIds ?? []), bookmarkId]
      } else if (!shouldContain && contains) {
        collection.bookmarkIds = collection.bookmarkIds!.filter(
          id => id !== bookmarkId,
        )
      }
    })
  }

  /** A collection opened by public link: not in the library, but on the map. */
  const publicCollection = shallowRef<{ id: string; places: Bookmark[] } | null>(null)

  /**
   * The places in a collection, whichever way it stores them. A private
   * collection's only exist once its points are decrypted this session.
   */
  const getCollectionPlaces = computed(() => {
    const pointsStore = useEncryptedPointsStore()
    return (id: string): Bookmark[] => {
      if (publicCollection.value?.id === id) return publicCollection.value.places
      const collection = getCollectionById.value(id)
      if (!collection) return []
      if (collection.scheme !== 'user-e2ee') return collection.bookmarks ?? []
      return pointsStore
        .getPoints(id)
        .map(point => pointAsBookmark(point, collection.userId))
    }
  })

  function clear() {
    collections.value = []
    lastSavedCollectionId.value = null
    openCollectionId.value = null
    publicCollection.value = null
  }

  return {
    collections,
    lastSavedCollectionId,
    getCollectionPlaces,
    publicCollection,
    setLastSavedCollectionId,
    openCollectionId,
    placeTypeFilter,
    getCollectionById,
    setCollections,
    updateCollection,
    setArchivedAt,
    remapBookmarkId,
    getCollectionIdsForBookmark,
    removeCollection,
    removeBookmarkFromCollections,
    setBookmarkCollections,
    addBookmarkToCollection,
    removeBookmarkFromSingleCollection,
    updateBookmarkCollections,
    normalizeCollection,
    clear,
  }
})

export const collectionsAccountScope: AccountScope = {
  storageKeys: ['collections', 'last-saved-collection-id'],
  storeId: useCollectionsStore.$id,
  clear: () => useCollectionsStore().clear(),
}
