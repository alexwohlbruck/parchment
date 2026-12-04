<script setup lang="ts">

import { FolderIcon } from 'lucide-vue-next'
import LibraryEmptyState from '@/components/library/LibraryEmptyState.vue'
import { useCollectionsService } from '@/services/library/collections.service'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useLibraryList } from '@/composables/library/useLibraryList'
import { storeToRefs } from 'pinia'
import CollectionList from '@/components/library/collections/CollectionList.vue'
import { createCollectionFromDialog } from '@/components/library/collections/collection-dialog'

const collectionsService = useCollectionsService()
const collectionsStore = useCollectionsStore()
const { collections } = storeToRefs(collectionsStore)
const { load, loading, showEmptyState, showOffline } = useLibraryList(
  collections,
  collectionsService.fetchCollections,
)
</script>

<template>
  <div class="min-h-full flex flex-col">
    <LibraryEmptyState
      v-if="showEmptyState"
      :icon="FolderIcon"
      entity-id="collections"
      :offline="showOffline"
      class="flex-1"
      @retry="load"
      @add="createCollectionFromDialog"
    />

    <CollectionList
      v-else
      :collections="collections"
      :loading="loading"
      class="flex-1"
    />
  </div>
</template>
