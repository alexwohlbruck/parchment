<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRouter, useRoute, type RouteLocationNormalizedLoaded } from 'vue-router'
import { storeToRefs } from 'pinia'
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { AppRoute } from '@/router/app-route'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'
import UpgradeBanner from '@/components/subscription/UpgradeBanner.vue'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useRoutesStore } from '@/stores/library/routes.store'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'
import { useI18n } from 'vue-i18n'
import { ArchiveIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import SheetFooter from '@/components/sheet/SheetFooter.vue'
import { CountBadge } from '@/components/ui/count-badge'
import { useArchivedItems, type ArchiveKind } from '@/composables/library/useArchivedItems'

const authService = useAuthService()
const canAccessLibrary = computed(() => authService.hasPermission(PermissionId.LIBRARY_READ))

const collectionsStore = useCollectionsStore()
const layersStore = useLayersStore()
const routesStore = useRoutesStore()
const canvasesStore = useCanvasesStore()
const savedTripsStore = useSavedTripsStore()
const { collections } = storeToRefs(collectionsStore)
const { userLayers } = storeToRefs(layersStore)
const { routes } = storeToRefs(routesStore)
const { canvases } = storeToRefs(canvasesStore)
const { trips } = storeToRefs(savedTripsStore)

const tabs = [
  { id: 'collections', route: AppRoute.LIBRARY_COLLECTIONS },
  { id: 'routes', route: AppRoute.LIBRARY_ROUTES },
  { id: 'trips', route: AppRoute.LIBRARY_TRIPS },
  { id: 'layers', route: AppRoute.LIBRARY_LAYERS },
  { id: 'canvases', route: AppRoute.LIBRARY_CANVASES },
]

const unarchived = (items: { archivedAt?: string | null }[]) =>
  items.filter(item => !item.archivedAt).length || null

const tabCounts = computed<Record<string, number | null>>(() => ({
  collections: unarchived(collections.value),
  layers: userLayers.value.length || null,
  routes: unarchived(routes.value),
  trips: unarchived(trips.value),
  canvases: unarchived(canvases.value),
}))

const router = useRouter()
const { t } = useI18n()
const route = useRoute()

const tabValue = ref('collections')

function getTabIdFromRouteName(routeName: RouteLocationNormalizedLoaded['name']) {
  const tab = tabs.find(tab => tab.route === routeName)
  return tab ? tab.id : 'collections'
}

watch(
  () => route.name,
  newRouteName => {
    if (newRouteName) {
      tabValue.value = getTabIdFromRouteName(newRouteName)
    }
  },
  { immediate: true },
)

const tabStrip = useTemplateRef<HTMLElement>('tabStrip')
watch([tabValue, tabStrip], async ([, strip]) => {
  await nextTick()
  strip
    ?.querySelector('[data-state=active]')
    ?.scrollIntoView({ inline: 'nearest', block: 'nearest', behavior: 'smooth' })
})

const archived = useArchivedItems()
const archivedCount = computed(() => archived.counts.value[tabValue.value as ArchiveKind] ?? 0)

function openArchive() {
  router.push({ name: AppRoute.LIBRARY_ARCHIVE, params: { kind: tabValue.value } })
}

function handleTabChange(tabId: string | number) {
  const tab = tabs.find(t => t.id === String(tabId))
  if (tab) {
    router.push({ name: tab.route })
  }
}
</script>

<template>
  <PanelLayout>
    <template v-if="canAccessLibrary">
      <h1 class="text-2xl font-semibold mb-3">{{ t('library.title') }}</h1>
      <Tabs
        :model-value="tabValue"
        @update:model-value="handleTabChange"
        class="w-full flex-1 flex flex-col"
      >
        <div
          ref="tabStrip"
          class="-mx-3 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
          style="width: calc(100% + 1.5rem)"
        >
          <TabsList variant="linear" class="w-max min-w-full px-3">
            <TabsTrigger
              v-for="tab in tabs"
              :key="tab.id"
              :value="tab.id"
              variant="linear"
              :count="tabCounts[tab.id]"
            >
              {{ t(`palette.commands.goto.pages.${tab.id}`) }}
            </TabsTrigger>
          </TabsList>
        </div>

        <div class="flex-1 pt-3">
          <router-view />
        </div>
      </Tabs>

      <SheetFooter
        v-if="archivedCount"
        class="px-3 py-2 md:-mx-3 md:-mb-4 bg-background/80 backdrop-blur-xl border-t border-border/50"
      >
        <Button variant="ghost" class="w-full justify-start gap-2 text-muted-foreground" @click="openArchive">
          <ArchiveIcon class="size-4" />
          {{ t('library.archived') }}
          <CountBadge :count="archivedCount" />
        </Button>
      </SheetFooter>
    </template>
    <UpgradeBanner v-else feature="library" required-tier="basic" />
  </PanelLayout>
</template>
