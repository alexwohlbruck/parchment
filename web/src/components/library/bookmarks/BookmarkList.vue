<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { Button } from '@/components/ui/button'
import { useI18n } from 'vue-i18n'
import { Spinner } from '@/components/ui/spinner'
import { EmptyState } from '@/components/ui/empty-state'
import { SearchIcon } from 'lucide-vue-next'
import BookmarkCard from '@/components/library/bookmarks/BookmarkCard.vue'
import LibraryListToolbar from '@/components/library/LibraryListToolbar.vue'
import { useLibrarySort } from '@/composables/library/useLibrarySort'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import { useBookmarksService } from '@/services/library/bookmarks.service'
import type { Bookmark } from '@/types/library.types'

const props = defineProps<{
  bookmarks: Bookmark[]
  loading?: boolean
  collectionId?: string
  /** Rows are encrypted copies; the parent removes them. */
  encrypted?: boolean
}>()

const emit = defineEmits<{ remove: [bookmark: Bookmark] }>()

const { t } = useI18n()
const bookmarksService = useBookmarksService()

const searchQuery = ref('')

/** Removed here ahead of the store catching up; cleared whenever the list arrives anew. */
const removedIds = ref(new Set<string>())
watch(
  () => props.bookmarks,
  () => {
    removedIds.value = new Set()
  },
)

const searchedBookmarks = computed(() => {
  const visible = props.bookmarks.filter(b => !removedIds.value.has(b.id))
  return searchQuery.value
    ? fuzzyFilter(visible, searchQuery.value, {
        keys: ['name', 'frequentType', 'address'],
        preserveOrder: true,
      })
    : visible
})

const { sortBy, sortOrder, setSortBy, sorted: filteredBookmarks } = useLibrarySort(searchedBookmarks)

const sortOptions = computed(() => [
  { value: 'name' as const, label: t('general.name') },
  { value: 'updatedAt' as const, label: t('general.lastModified') },
  { value: 'createdAt' as const, label: t('general.dateAdded') },
])

// Handle bookmark removed from the *current* collection context
async function handleRemoveFromCollection(bookmark: Bookmark) {
  if (props.encrypted) {
    emit('remove', bookmark)
  } else if (props.collectionId) {
    const success = await bookmarksService.removeBookmark(
      bookmark.id,
      [props.collectionId], // Only remove from this specific collection context
      bookmark.name, // Pass name for potential toast message
    )
    if (success) {
      removedIds.value = new Set(removedIds.value).add(bookmark.id)
    }
  } else {
    console.warn(
      '[BookmarkList] handleRemoveFromCollection called without collectionId',
    )
  }
}
</script>

<template>
  <div class="h-full flex flex-col gap-2">
    <LibraryListToolbar
      v-model:search="searchQuery"
      :placeholder="t('library.search.bookmarks')"
      :sort-options="sortOptions"
      :sort-by="sortBy"
      :sort-order="sortOrder"
      @sort="setSortBy"
    />

    <slot name="filters" />

    <div v-if="loading" class="flex-1 flex items-center justify-center">
      <Spinner />
    </div>

    <div
      v-else-if="filteredBookmarks.length === 0"
      class="flex-1 flex items-center justify-center"
    >
      <EmptyState
        :icon="searchQuery ? SearchIcon : undefined"
        :title="
          searchQuery
            ? t('library.empty.searchResults', {
                entityPlural: t('library.entities.bookmarks.title.plural'),
              })
            : t('library.empty.collectionBookmarks')
        "
      >
        <Button v-if="searchQuery" size="sm" variant="outline" @click="searchQuery = ''">
          {{ t('general.clearSearch') }}
        </Button>
      </EmptyState>
    </div>

    <div v-else class="flex flex-col gap-2 pb-4 flex-1">
      <BookmarkCard
        v-for="bookmark in filteredBookmarks"
        :key="bookmark.id"
        :bookmark="bookmark"
        :collection-id="collectionId"
        :encrypted="encrypted"
        @remove-from-collection="handleRemoveFromCollection"
        class="w-full"
      />
    </div>
  </div>
</template>
