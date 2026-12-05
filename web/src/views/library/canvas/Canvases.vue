<script setup lang="ts">
/**
 * The Canvases tab: the user's own maps, each toggleable onto the main map.
 */
import { SearchInput } from '@/components/ui/search-input'
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useCanvasesService } from '@/services/library/canvases.service'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import CanvasCard from '@/components/library/canvas/CanvasCard.vue'
import CanvasDialog from '@/components/library/canvas/CanvasDialog.vue'
import { EmptyState } from '@/components/ui/empty-state'
import { useConnectivity } from '@/composables/useConnectivity'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { MapIcon, PlusIcon, SearchIcon } from 'lucide-vue-next'
import type { Canvas } from '@/types/canvas.types'

const { t } = useI18n()
const router = useRouter()
const canvasesStore = useCanvasesStore()
const canvasesService = useCanvasesService()
const { canvases } = storeToRefs(canvasesStore)

const { isOffline, onReconnected } = useConnectivity()
const loading = ref(canvases.value.length === 0)
const dialogOpen = ref(false)
const editing = ref<Canvas | null>(null)
const searchQuery = ref('')

async function load() {
  await canvasesService.fetchCanvases()
  loading.value = false
}

onMounted(load)
onReconnected(load)

// Nothing to show and no way to fetch — offline state, not "no canvases".
const showOffline = computed(
  () => isOffline.value && !loading.value && canvases.value.length === 0,
)

const sorted = computed(() =>
  canvases.value.filter(c => !c.archivedAt).sort(
    (a, b) =>
      new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime(),
  ),
)

const filtered = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return sorted.value
  return sorted.value.filter(canvas =>
    (canvas.name ?? '').toLowerCase().includes(q),
  )
})

function create() {
  editing.value = null
  dialogOpen.value = true
}

function rename(canvas: Canvas) {
  editing.value = canvas
  dialogOpen.value = true
}

function openCreated(canvas: Canvas) {
  router.push({ name: AppRoute.CANVAS_EDITOR, params: { id: canvas.id } })
}
</script>

<template>
  <CanvasDialog
    v-model:open="dialogOpen"
    :canvas="editing"
    @created="openCreated"
  />

  <div v-if="loading" class="flex-1 flex items-center justify-center py-12">
    <Spinner />
  </div>

  <div
    v-else-if="!sorted.length"
    class="min-h-full flex items-start justify-center p-4"
  >
    <EmptyState
      :icon="MapIcon"
      :title="t('canvases.empty.title')"
      :description="t('canvases.empty.description')"
      :offline="showOffline"
      offline-actions
      class="mt-20"
      @retry="load"
    >
      <Button size="sm" variant="outline" class="gap-1.5" @click="create">
        <PlusIcon class="size-3" />
        {{ t('canvases.actions.new') }}
      </Button>
    </EmptyState>
  </div>

  <div v-else class="min-h-full flex flex-col gap-2">
    <div class="flex items-center gap-2">
      <SearchInput class="flex-1" v-model="searchQuery" :placeholder="t('canvases.search.placeholder')" />
      <Button
        variant="outline"
        size="icon"
        class="h-10 w-10"
        :aria-label="t('canvases.actions.new')"
        :title="t('canvases.actions.new')"
        @click="create"
      >
        <PlusIcon class="h-4 w-4" />
      </Button>
    </div>

    <div v-if="filtered.length" class="flex flex-col gap-2 pb-4">
      <CanvasCard
        v-for="canvas in filtered"
        :key="canvas.id"
        :canvas="canvas"
        class="w-full"
        @rename="rename"
      />
    </div>

    <EmptyState
      v-else
      :icon="SearchIcon"
      :title="t('canvases.search.noResults')"
      variant="inline"
    />
  </div>
</template>
