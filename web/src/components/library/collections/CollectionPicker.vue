<script setup lang="ts">
import { computed, ref, onMounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Input } from '@/components/ui/input'
import { ItemIcon } from '@/components/ui/item-icon'
import { collectionIcon } from '@/lib/library/collection-display'
import { isSamePlace } from '@/lib/library/external-ids'
import { SearchIcon, CheckIcon, ClockIcon, LockIcon } from 'lucide-vue-next'
import { usePlaceCollections } from '@/composables/library/usePlaceCollections'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useCollectionsService } from '@/services/library/collections.service'
import { useBookmarksService } from '@/services/library/bookmarks.service'
import {
  FREQUENT_TYPES,
  FREQUENT_META,
  type FrequentType,
} from '@/lib/library/frequents'
import { createCollectionFromDialog } from './collection-dialog'
import { storeToRefs } from 'pinia'
import type {
  Bookmark,
  Collection,
} from '@/types/library.types'
import type { Place } from '@/types/place.types'
import { getThemeColorClasses } from '@/lib/color/theme-color'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import { api } from '@/lib/api'
import { isOffline } from '@/lib/connectivity'
import { isOfflineId } from '@/lib/sync/offline-id'
import { Separator } from '@/components/ui/separator'
import { Button } from '@/components/ui/button'
import { canWriteCollection } from '@/lib/library/collection-access'

// Drives whichever mode applies for the given props at click time:
//   - When a `bookmark` is in play, taps toggle collection membership.
//   - When only `place` is in play (no bookmark yet), the first tap
//     creates the bookmark in the picked collection.
//   - If a bookmark gets removed from its last collection mid-session,
//     the server deletes it and we transparently swap to `place` mode
//     so further taps re-create it under whichever collection the user
//     picks next. Picker stays open the whole time — closing is
//     explicit via the Done button.
const props = defineProps<{
  bookmark?: Bookmark
  place?: Place
}>()

const emit = defineEmits<{
  (e: 'done'): void
  (e: 'bookmark-deleted'): void
  (e: 'bookmark-created', bookmark: Bookmark, collectionIds: string[]): void
  (e: 'collections-changed', collectionIds: string[]): void
}>()

const collectionsStore = useCollectionsStore()
const bookmarksStore = useBookmarksStore()
const collectionsService = useCollectionsService()
const bookmarksService = useBookmarksService()
const { collections, lastSavedCollectionId } = storeToRefs(collectionsStore)
const { t } = useI18n()
const collectionSearchQuery = ref('')
const searchInputRef = ref<HTMLInputElement | null>(null)
const isTogglingCollection = ref(false)
const bookmarkCollectionIds = ref<string[]>([])

// Local mirror of the bookmark prop. Lets us flip into place-mode on
// the spot when the user empties the bookmark to zero collections —
// the parent's prop update lands a tick later but we don't want to
// wait or block the next click on stale state.
const currentBookmark = ref<Bookmark | undefined>(props.bookmark)

const storedBookmark = computed(() =>
  currentBookmark.value?.id
    ? bookmarksStore.getBookmarkById(currentBookmark.value.id)
    : undefined,
)
const { privatePoints } = usePlaceCollections(() => ({
  externalIds: props.place?.externalIds ?? storedBookmark.value?.externalIds,
}))

// Undo and redo delete, re-create and re-file the bookmark under an open
// picker, so follow the store rather than the copy taken when it opened.
const liveBookmark = computed(() => {
  const externalIds = props.place?.externalIds ?? currentBookmark.value?.externalIds
  if (!externalIds) return storedBookmark.value
  return bookmarksStore.bookmarks.find(b => isSamePlace(externalIds, b.externalIds))
})

watch(
  () => {
    const id = liveBookmark.value?.id
    return id ? `${id}:${collectionsStore.getCollectionIdsForBookmark(id).join()}` : ''
  },
  () => {
    if (isTogglingCollection.value) return
    const bookmark = liveBookmark.value
    currentBookmark.value = bookmark
    applyCollectionIds(bookmark ? collectionsStore.getCollectionIdsForBookmark(bookmark.id) : [])
  },
)

function isInCollection(collection: Collection) {
  return (
    bookmarkCollectionIds.value.includes(collection.id) ||
    privatePoints.value.has(collection.id)
  )
}

/** Viewers can't write, and a private collection needs its key on this device. */
function canSaveTo(collection: Collection) {
  return canWriteCollection(collection) && !(collection.scheme === 'user-e2ee' && collection.locked)
}

/** Archived collections stay listed only while this place is in them, so it can be taken out. */
function isListed(collection: Collection) {
  return (
    canSaveTo(collection) &&
    (!collection.archivedAt || bookmarkCollectionIds.value.includes(collection.id))
  )
}

watch(
  () => props.bookmark?.id,
  async (id, oldId) => {
    if (id !== oldId) {
      currentBookmark.value = props.bookmark
      if (id) {
        await fetchCollectionsForBookmark()
      } else {
        bookmarkCollectionIds.value = []
      }
    }
  },
)

onMounted(async () => {
  if (collections.value.length === 0) {
    await collectionsService.fetchCollections()
  }
  // Snapshot the order AFTER fetchCollections so a freshly-loaded list
  // gets indexed; otherwise an empty store would freeze to an empty
  // map and every row would land in the "appended at the bottom"
  // bucket.
  frozenOrder.value = buildFrozenOrder()
  if (currentBookmark.value?.id) {
    await fetchCollectionsForBookmark()
  }
})

/**
 * Which collections this bookmark is in.
 *
 * Local state answers this on its own — the app already holds every
 * collection and the bookmark's membership — so show that immediately and
 * treat the server only as a refresh. It used to fetch first and blank the
 * list on any failure, so offline the picker claimed a saved place belonged
 * to nothing, and one tap would have removed it from collections it was
 * still in.
 */
function applyCollectionIds(ids: string[]) {
  bookmarkCollectionIds.value = ids
  // Re-sync the parent's cached collection set in case it drifted — the
  // badge on the bookmark button reads from there, and a stale count would
  // mislead until the next toggle.
  emit('collections-changed', ids)
}

async function fetchCollectionsForBookmark() {
  const id = currentBookmark.value?.id
  if (!id) {
    bookmarkCollectionIds.value = []
    return
  }

  applyCollectionIds(collectionsStore.getCollectionIdsForBookmark(id))

  // Offline reads are suppressed; local state is already correct and the
  // sync queue owns any pending changes.
  if (isOffline.value || isOfflineId(id)) return

  try {
    const response = await api.get(
      `/library/bookmarks/${id}/collections`,
    )
    const ids = response.data.map((collection: Collection) => collection.id)
    applyCollectionIds(ids)
    // Keep the store in step with the server's answer so the next open
    // renders instantly and correctly.
    collectionsStore.updateBookmarkCollections(id, ids)
  } catch (error) {
    console.error(
      `[CollectionPicker] Error fetching collections for bookmark ${id}:`,
      error,
    )
    // Keep what local state told us rather than falsely showing none.
  }
}

// Snapshot the sort order at mount time and freeze it for the lifetime
// of the picker. Without this, every collection write (toggling
// membership, creating a new collection) bumps `updatedAt` and the
// recency-sorted list re-shuffles under the user's finger — the row
// they were about to tap moves before the click lands. The freeze gets
// reset whenever the picker is mounted again (i.e. opened).
const frozenOrder = ref<Map<string, number>>(new Map())

function buildFrozenOrder(): Map<string, number> {
  const writable = collections.value.filter(isListed)
  const lastSavedId = lastSavedCollectionId.value
  const ordered = writable
    .slice()
    .sort((a, b) => {
      // Pin the last-saved collection to the top — it's the most likely
      // target on first save and matches the badge in the trigger.
      if (a.id === lastSavedId) return -1
      if (b.id === lastSavedId) return 1
      return new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime()
    })
  return new Map(ordered.map((c, i) => [c.id, i]))
}

const sortedAndFilteredCollections = computed(() => {
  const writableCollections = collections.value.filter(isListed)

  const sourceCollections = fuzzyFilter(
    writableCollections,
    collectionSearchQuery.value,
    {
      keys: ['name', 'description'],
      preserveOrder: true,
    },
  )

  // Apply the frozen order. Collections that didn't exist when the
  // picker opened (e.g. one the user just created via the dialog) get
  // appended at the bottom in store order — they weren't in the
  // snapshot's index, so `Infinity` puts them last and stable.
  const order = frozenOrder.value
  const sorted = sourceCollections.slice().sort((a, b) => {
    const ai = order.get(a.id) ?? Infinity
    const bi = order.get(b.id) ?? Infinity
    return ai - bi
  })

  return sorted
})

function getDisplayName(collection: Collection): string {
  return collectionsService.getCollectionDisplayName(collection)
}

function preventPropagation(event: Event) {
  event.stopPropagation()
}

function handleKeydown(event: KeyboardEvent) {
  const preventedKeys = ['ArrowDown', 'ArrowUp', 'Enter', 'Tab', ' ']
  if (preventedKeys.includes(event.key)) {
    event.stopPropagation()
  }
}

// ── Quick set: Home / Work / School ─────────────────────────────────
// The preset tag currently pointing at this place's bookmark (if any).
// Reads from the store so it reacts to set/clear immediately.
const frequentTypes = FREQUENT_TYPES
// This place's own bookmark, if it exists in the store. A bookmark carries
// at most one preset type, so this drives the chip's active state.
const activePresetBookmark = computed(() => {
  const id = currentBookmark.value?.id
  let bm = id ? bookmarksStore.getBookmarkById(id) : undefined
  if (!bm && props.place?.externalIds) {
    const ids = props.place.externalIds
    bm = bookmarksStore.bookmarks.find(b => isSamePlace(ids, b.externalIds))
  }
  return bm ?? null
})
const activePreset = computed<FrequentType | null>(
  () => (activePresetBookmark.value?.frequentType as FrequentType) ?? null,
)

const isSettingPreset = ref(false)

async function togglePreset(type: FrequentType) {
  if (isSettingPreset.value) return
  isSettingPreset.value = true
  try {
    if (activePreset.value === type) {
      // Untag just this place — other Home/Work/School places are untouched.
      const id = activePresetBookmark.value?.id
      if (id) await bookmarksService.clearFrequent(id)
      return
    }
    if (!props.place) return
    const result = await bookmarksService.setFrequent(props.place, type)
    // Setting a preset on an unsaved place creates the bookmark (in the
    // default collection). Adopt it so the picker reflects the new saved
    // state and the parent flips its bookmark button badge.
    if (result && !currentBookmark.value?.id) {
      currentBookmark.value = result
      await fetchCollectionsForBookmark()
      emit('bookmark-created', result, bookmarkCollectionIds.value)
    }
  } finally {
    isSettingPreset.value = false
  }
}

async function onCollectionClick(collection: Collection) {
  if (isTogglingCollection.value) return

  if (collection.scheme === 'user-e2ee') {
    await togglePrivate(collection)
  } else if (currentBookmark.value?.id) {
    await toggleCollection(collection.id)
  } else if (props.place) {
    await saveNewBookmark(collection.id)
  }
}

/** A private collection holds its own encrypted copy, apart from any bookmark. */
async function togglePrivate(collection: Collection) {
  isTogglingCollection.value = true
  try {
    const point = privatePoints.value.get(collection.id)
    if (point) {
      await bookmarksService.removeFromPrivateCollection(collection, point)
      return
    }
    const fields = props.place
      ? bookmarksService.placeFields(props.place)
      : storedBookmark.value
    if (fields) await bookmarksService.saveToPrivateCollection(collection, fields)
  } finally {
    isTogglingCollection.value = false
  }
}

async function toggleCollection(collectionId: string) {
  const id = currentBookmark.value?.id
  if (!id) return

  isTogglingCollection.value = true
  try {
    const isAdding = !bookmarkCollectionIds.value.includes(collectionId)
    const newCollectionIds = isAdding
      ? [...bookmarkCollectionIds.value, collectionId]
      : bookmarkCollectionIds.value.filter((cid) => cid !== collectionId)

    const updatedBookmark = await bookmarksService.updateBookmark(
      id,
      { collectionIds: newCollectionIds },
      // Surface "Added to {collection}" with a View action only on the
      // additive path — the remove path keeps the generic toast (no
      // good single destination to jump to).
      { addedCollectionId: isAdding ? collectionId : undefined },
    )

    if (updatedBookmark === undefined) {
      // Service-level error already toasted; leave local state alone so
      // the user can retry on the same row without it looking checked.
      return
    }

    if (updatedBookmark === null) {
      // Server deleted the bookmark (zero collections left). Don't close
      // the picker — flip to place-mode locally so the next tap creates
      // a fresh bookmark wherever the user points.
      bookmarkCollectionIds.value = []
      currentBookmark.value = undefined
      emit('bookmark-deleted')
      return
    }

    bookmarkCollectionIds.value = newCollectionIds
    emit('collections-changed', newCollectionIds)
  } catch (error) {
    console.error('[CollectionPicker] Error toggling collection:', error)
  } finally {
    isTogglingCollection.value = false
  }
}

async function saveNewBookmark(collectionId: string) {
  if (!props.place) return
  isTogglingCollection.value = true
  try {
    const bookmark = await bookmarksService.createBookmark(props.place, [
      collectionId,
    ])
    if (bookmark) {
      currentBookmark.value = bookmark
      bookmarkCollectionIds.value = [collectionId]
      emit('bookmark-created', bookmark, [collectionId])
    }
  } finally {
    isTogglingCollection.value = false
  }
}

async function openCreateCollectionDialog() {
  const newCollection = await createCollectionFromDialog()
  if (newCollection) await onCollectionClick(newCollection)
}
</script>

<template>
  <div class="flex flex-col gap-2 py-2">
    <h2 class="px-4 text-base font-semibold">
      {{ t('library.actions.addToCollection') }}
    </h2>

    <!-- Quick set: tag this place as Home / Work / School -->
    <div v-if="props.place" class="px-4 flex gap-1.5">
      <Button
        v-for="type in frequentTypes"
        :key="type"
        variant="outline"
        size="sm"
        class="flex-1 h-9 gap-1.5 px-2 font-normal"
        :class="activePreset === type ? 'border-primary text-primary bg-primary-tinted' : ''"
        :disabled="isSettingPreset"
        @click.prevent.stop="togglePreset(type)"
      >
        <ItemIcon
          :icon="FREQUENT_META[type].icon"
          :color="FREQUENT_META[type].color"
          size="xs"
          variant="ghost"
        />
        <span class="truncate">{{ t(FREQUENT_META[type].labelKey) }}</span>
      </Button>
    </div>

    <div
      class="px-4"
      @click.stop="preventPropagation"
      @keydown.stop="handleKeydown"
    >
      <div class="relative">
        <SearchIcon
          class="absolute left-2 top-1/2 -translate-y-1/2 size-3.5 text-muted-foreground"
        />
        <Input
          ref="searchInputRef"
          v-model="collectionSearchQuery"
          class="w-full md:h-9 pl-7"
          :placeholder="t('library.actions.searchCollections')"
          @keydown="handleKeydown"
        />
      </div>
    </div>

    <div
      v-if="sortedAndFilteredCollections.length > 0"
      class="max-h-[240px] overflow-y-auto px-2 flex flex-col gap-0.5"
    >
      <template
        v-for="collection in sortedAndFilteredCollections"
        :key="collection.id"
      >
        <Button
          variant="ghost"
          class="w-full justify-start h-auto min-h-11 px-2 py-2 text-sm font-normal flex items-center gap-2"
          :disabled="isTogglingCollection"
          @click.prevent.stop="onCollectionClick(collection)"
        >
          <div class="relative mr-0.5">
            <div
              class="size-7 rounded-sm flex items-center justify-center shrink-0"
              :class="getThemeColorClasses(collectionIcon(collection).color)"
            >
              <ItemIcon v-bind="collectionIcon(collection)" size="sm" />
            </div>
            <div
              v-if="collection.id === lastSavedCollectionId"
              class="absolute -top-1 -right-1 bg-muted text-muted-foreground ring-2 ring-background rounded-full p-[.15rem]"
              :title="t('library.entities.collections.lastSaved')"
            >
              <ClockIcon class="size-2.5" stroke-width="3" />
            </div>
          </div>

          <span class="grow min-w-0 text-left flex items-center gap-1.5">
            <span class="truncate">{{ getDisplayName(collection) }}</span>
            <LockIcon
              v-if="collection.scheme === 'user-e2ee'"
              class="size-3 text-muted-foreground shrink-0"
            />
          </span>
          <CheckIcon
            v-if="isInCollection(collection)"
            class="size-4 text-primary ml-auto"
          />
        </Button>
      </template>
    </div>

    <div
      v-else-if="collections.length === 0"
      class="px-4 py-4 text-center text-sm text-muted-foreground"
    >
      {{ t('library.empty.noCollections') }}
    </div>

    <div
      v-else-if="collectionSearchQuery"
      class="px-4 py-4 text-center text-sm text-muted-foreground"
    >
      {{
        t('library.empty.searchResults', {
          entityPlural: t('library.entities.collections.title.plural'),
        })
      }}
    </div>

    <Separator />

    <div class="px-2">
      <Button
        variant="ghost"
        class="w-full justify-start h-auto min-h-11 px-2 py-2 text-sm font-normal flex items-center gap-2"
        @click.prevent.stop="openCreateCollectionDialog"
      >
        <div class="relative mr-0.5">
          <div
            class="size-7 rounded-sm flex items-center justify-center shrink-0 bg-muted"
          >
            <ItemIcon icon="PlusIcon" color="parchment" size="sm" />
          </div>
        </div>
        <span class="grow min-w-0 text-left">
          {{ t('library.actions.createNewCollection') }}
        </span>
      </Button>
    </div>

    <Separator />

    <div class="px-2 pb-1">
      <Button
        class="w-full"
        size="sm"
        @click.prevent.stop="emit('done')"
      >
        {{ t('general.done') }}
      </Button>
    </div>
  </div>
</template>
