<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { ref } from 'vue'
import { RouteIcon, PlusIcon, UploadIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { EmptyState } from '@/components/ui/empty-state'
import { capitalize } from '@/lib/string'
import { useLibraryList } from '@/composables/library/useLibraryList'
import { useRoutesService } from '@/services/library/routes.service'
import { useRoutesStore } from '@/stores/library/routes.store'
import RouteList from '@/components/library/routes/RouteList.vue'
import RouteImportDialog from '@/components/library/routes/RouteImportDialog.vue'

const { t } = useI18n()
const importDialog = ref<InstanceType<typeof RouteImportDialog> | null>(null)
const routesService = useRoutesService()
const routesStore = useRoutesStore()
const { routes } = storeToRefs(routesStore)
const { load, loading, showEmptyState, showOffline } = useLibraryList(
  routes,
  routesService.fetchRoutes,
)
</script>

<template>
  <div class="min-h-full flex flex-col">
    <EmptyState
      v-if="showEmptyState"
      :icon="RouteIcon"
      :title="
        capitalize(
          t('library.empty.message', {
            entityPlural: t('library.entities.routes.title.plural'),
          }),
        )
      "
      :offline="showOffline"
      offline-actions
      class="mt-24"
      @retry="load"
    >
      <Button variant="outline" size="sm" class="gap-1.5" as-child>
        <RouterLink :to="{ name: 'route-builder' }">
          <PlusIcon class="size-3" />
          {{
            capitalize(
              t('library.empty.action', {
                entitySingular: t('library.entities.routes.title.singular'),
              }),
            )
          }}
        </RouterLink>
      </Button>
      <Button variant="ghost" size="sm" class="gap-1.5" @click="importDialog?.pick()">
        <UploadIcon class="size-3" />
        Import GPX or KML
      </Button>
      <RouteImportDialog ref="importDialog" />
    </EmptyState>

    <RouteList v-else :routes="routes" :loading="loading" class="flex-1" />
  </div>
</template>
