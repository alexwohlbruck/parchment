<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { EmptyState } from '@/components/ui/empty-state'
import { Spinner } from '@/components/ui/spinner'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { PencilLineIcon, PlusIcon, RouteIcon, UploadIcon } from 'lucide-vue-next'
import RouteCard from '@/components/library/routes/RouteCard.vue'
import RouteImportDialog from '@/components/library/routes/RouteImportDialog.vue'
import LibraryListToolbar from '@/components/library/LibraryListToolbar.vue'
import { useLibrarySort } from '@/composables/library/useLibrarySort'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import { AppRoute } from '@/router/app-route'
import type { Route } from '@/types/routes.types'

const props = defineProps<{
  routes: Route[]
  loading?: boolean
}>()

const router = useRouter()
const { t } = useI18n()

const importDialog = ref<InstanceType<typeof RouteImportDialog> | null>(null)
const searchQuery = ref('')

function routeDistance(r: Route): number {
  return r.distance ?? r.body?.stats?.distance ?? 0
}

const activeRoutes = computed(() => props.routes.filter(r => !r.archivedAt))

const searchedRoutes = computed(() =>
  searchQuery.value
    ? fuzzyFilter(activeRoutes.value, searchQuery.value, {
        keys: ['name', 'description'],
        preserveOrder: true,
      })
    : activeRoutes.value,
)

const { sortBy, sortOrder, setSortBy, sorted: filteredRoutes } = useLibrarySort(searchedRoutes, {
  distance: (a: Route, b: Route) => routeDistance(a) - routeDistance(b),
})

const sortOptions = computed(() => [
  { value: 'name' as const, label: t('general.name') },
  { value: 'updatedAt' as const, label: t('general.lastModified') },
  { value: 'distance' as const, label: t('library.sort.distance') },
])

function createRoute() {
  router.push({ name: AppRoute.ROUTE_BUILDER })
}
</script>

<template>
  <div class="h-full flex flex-col gap-2">
    <LibraryListToolbar
      v-model:search="searchQuery"
      :placeholder="t('library.search.routes')"
      :sort-options="sortOptions"
      :sort-by="sortBy"
      :sort-order="sortOrder"
      @sort="setSortBy"
    >
      <template #actions>
        <DropdownMenu>
          <DropdownMenuTrigger as-child>
            <Button
              variant="outline"
              size="icon"
              class="h-10 w-10"
              :aria-label="t('library.actions.newRoute')"
              :title="t('library.actions.newRoute')"
            >
              <PlusIcon class="h-4 w-4" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            <DropdownMenuItem @click="createRoute">
              <PencilLineIcon /> {{ t('library.routeImport.draw') }}
            </DropdownMenuItem>
            <DropdownMenuItem @click="importDialog?.pick()">
              <UploadIcon /> {{ t('library.routeImport.action') }}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
        <RouteImportDialog ref="importDialog" />
      </template>
    </LibraryListToolbar>

    <div v-if="loading" class="flex-1 flex items-center justify-center">
      <Spinner />
    </div>

    <div
      v-else-if="filteredRoutes.length === 0"
      class="flex-1 flex items-center justify-center"
    >
      <EmptyState
        :icon="RouteIcon"
        :title="
          searchQuery
            ? t('library.empty.searchResults', {
                entityPlural: t('library.entities.routes.title.plural'),
              })
            : t('library.empty.noRoutes')
        "
      >
        <Button v-if="searchQuery" size="sm" variant="outline" @click="searchQuery = ''">
          {{ t('general.clearSearch') }}
        </Button>
      </EmptyState>
    </div>

    <div v-else class="flex flex-col gap-2 pb-4 flex-1">
      <RouteCard
        v-for="route in filteredRoutes"
        :key="route.id"
        :route="route"
        class="w-full"
      />
    </div>
  </div>
</template>
