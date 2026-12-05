<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { RouteIcon } from 'lucide-vue-next'
import LibraryEmptyState from '@/components/library/LibraryEmptyState.vue'
import { AppRoute } from '@/router/app-route'
import { useLibraryList } from '@/composables/library/useLibraryList'
import { useRoutesService } from '@/services/library/routes.service'
import { useRoutesStore } from '@/stores/library/routes.store'
import RouteList from '@/components/library/routes/RouteList.vue'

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
    />

    <RouteList v-else :routes="routes" :loading="loading" class="flex-1" />
  </div>
</template>
