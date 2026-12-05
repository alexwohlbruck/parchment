<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouteIcon, UploadIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import LibraryEmptyState from '@/components/library/LibraryEmptyState.vue'
import { AppRoute } from '@/router/app-route'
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
    <LibraryEmptyState
      v-if="showEmptyState"
      :icon="RouteIcon"
      entity-id="routes"
      :offline="showOffline"
      offline-actions
      :to="{ name: AppRoute.ROUTE_BUILDER }"
      @retry="load"
    >
      <template #extra>
        <Button variant="ghost" size="sm" class="gap-1.5" @click="importDialog?.pick()">
          <UploadIcon class="size-3" />
          {{ t('library.routeImport.action') }}
        </Button>
        <RouteImportDialog ref="importDialog" />
      </template>
    </LibraryEmptyState>

    <RouteList v-else :routes="routes" :loading="loading" class="flex-1" />
  </div>
</template>
