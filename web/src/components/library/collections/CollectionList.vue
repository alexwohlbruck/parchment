<script setup lang="ts">
import { ref, computed } from 'vue'
import { Button } from '@/components/ui/button'
import { useI18n } from 'vue-i18n'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { EmptyState } from '@/components/ui/empty-state'
import { SearchIcon, PlusIcon, FilterIcon, CheckIcon } from 'lucide-vue-next'
import CollectionCard from '@/components/library/collections/CollectionCard.vue'
import LibraryListToolbar from '@/components/library/LibraryListToolbar.vue'
import { useLibrarySort } from '@/composables/library/useLibrarySort'
import { createCollectionFromDialog } from './collection-dialog'
import FrequentPlacesRow from '@/components/library/bookmarks/FrequentPlacesRow.vue'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import type { Collection } from '@/types/library.types'

const props = defineProps<{
  collections: Collection[]
  loading?: boolean
}>()

const { t } = useI18n()

const searchQuery = ref('')
// Ownership filter: 'all' shows both, 'mine' hides collections the caller
// was only invited to, 'shared' hides their own. Keys a computed below.
type OwnershipFilter = 'all' | 'mine' | 'shared'
const ownershipFilter = ref<OwnershipFilter>('all')

const sharedCount = computed(
  () => props.collections.filter((c) => c.role && c.role !== 'owner').length,
)

const activeCollections = computed(() => props.collections.filter(c => !c.archivedAt))

const searchedCollections = computed(() => {
  let result = searchQuery.value
    ? fuzzyFilter(activeCollections.value, searchQuery.value, {
        keys: ['name', 'description'],
        preserveOrder: true,
      })
    : activeCollections.value

  // Ownership filter runs after search so users can still find anything by
  // name even when "Shared with me" is active.
  if (ownershipFilter.value === 'mine') {
    result = result.filter((c) => !c.role || c.role === 'owner')
  } else if (ownershipFilter.value === 'shared') {
    result = result.filter((c) => c.role && c.role !== 'owner')
  }

  return result
})

const { sortBy, sortOrder, setSortBy, sorted: filteredCollections } =
  useLibrarySort(searchedCollections)

const sortOptions = computed(() => [
  { value: 'name' as const, label: t('general.name') },
  { value: 'updatedAt' as const, label: t('general.lastModified') },
  { value: 'createdAt' as const, label: t('general.dateAdded') },
])

async function createCollection() {
  await createCollectionFromDialog()
}
</script>

<template>
  <div class="h-full flex flex-col gap-2">
    <LibraryListToolbar
      v-model:search="searchQuery"
      :placeholder="t('library.search.collections')"
      :sort-options="sortOptions"
      :sort-by="sortBy"
      :sort-order="sortOrder"
      @sort="setSortBy"
    >
      <template #filters>
        <!-- Ownership filter: All / Mine / Shared with me. Hidden when the
             user has no shared collections yet so the UI stays clean. -->
        <DropdownMenu v-if="sharedCount > 0">
          <DropdownMenuTrigger asChild>
            <Button
              variant="outline"
              size="icon"
              class="h-10 w-10"
              :class="{ 'ring-1 ring-primary': ownershipFilter !== 'all' }"
              :title="t('library.collections.filter.label')"
            >
              <FilterIcon class="h-4 w-4" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            <DropdownMenuItem @click="ownershipFilter = 'all'">
              <CheckIcon
                v-if="ownershipFilter === 'all'"
                class="size-4 mr-2"
              />
              <span v-else class="inline-block size-4 mr-2" />
              {{ t('library.collections.filter.all') }}
            </DropdownMenuItem>
            <DropdownMenuItem @click="ownershipFilter = 'mine'">
              <CheckIcon
                v-if="ownershipFilter === 'mine'"
                class="size-4 mr-2"
              />
              <span v-else class="inline-block size-4 mr-2" />
              {{ t('library.collections.filter.mine') }}
            </DropdownMenuItem>
            <DropdownMenuItem @click="ownershipFilter = 'shared'">
              <CheckIcon
                v-if="ownershipFilter === 'shared'"
                class="size-4 mr-2"
              />
              <span v-else class="inline-block size-4 mr-2" />
              {{ t('library.collections.filter.shared') }}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </template>
      <template #actions>
        <Button
          variant="outline"
          size="icon"
          class="h-10 w-10"
          :aria-label="t('library.actions.newCollection')"
          :title="t('library.actions.newCollection')"
          @click="createCollection"
        >
          <PlusIcon class="h-4 w-4" />
        </Button>
      </template>
    </LibraryListToolbar>

    <!-- Home / Work / School quick places -->
    <FrequentPlacesRow />

    <div v-if="loading" class="flex-1 flex items-center justify-center">
      <Spinner />
    </div>

    <div
      v-else-if="filteredCollections.length === 0"
      class="flex-1 flex items-center justify-center"
    >
      <EmptyState
        :icon="searchQuery ? SearchIcon : undefined"
        :title="
          searchQuery
            ? t('library.empty.searchResults', {
                entityPlural: t('library.entities.collections.title.plural'),
              })
            : t('library.empty.noCollectionsFound')
        "
      >
        <Button v-if="searchQuery" size="sm" variant="outline" @click="searchQuery = ''">
          {{ t('general.clearSearch') }}
        </Button>
      </EmptyState>
    </div>

    <div v-else class="flex flex-col gap-2 pb-4 flex-1">
      <CollectionCard
        v-for="collection in filteredCollections"
        :key="collection.id"
        :collection="collection"
        class="w-full"
      />

    </div>
  </div>
</template>
