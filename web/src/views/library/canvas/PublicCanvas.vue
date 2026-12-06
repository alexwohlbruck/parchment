<script setup lang="ts">
/**
 * A canvas someone shared by link, read-only.
 *
 * Reachable signed out — that is the whole point of a public link — so it
 * fetches through the unauthenticated endpoint and never touches the canvases
 * store. Its layers render exactly as they do for the owner, because they go
 * through the same renderer; nothing here can edit them. Clicking a feature
 * or a named mark shows what it is.
 */
import { computed, onScopeDispose, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useCanvasesService } from '@/services/library/canvases.service'
import { useCanvasRendering } from '@/composables/canvas/useCanvasRendering'
import { useCanvasPicking } from '@/composables/canvas/useCanvasPicking'
import { useCanvasInspection } from '@/composables/canvas/useCanvasInspection'
import { useCanvasCamera } from '@/composables/canvas/useCanvasCamera'
import { useHotkeys } from '@/composables/useHotkeys'
import { mapEventBus } from '@/lib/event-bus'
import DetailPanelLayout from '@/components/sheet/layouts/DetailPanelLayout.vue'
import CanvasLegend from '@/components/library/canvas/data-layer/CanvasLegend.vue'
import CanvasLayerRow from '@/components/library/canvas/CanvasLayerRow.vue'
import CanvasFeaturePopup from '@/components/library/canvas/CanvasFeaturePopup.vue'
import { ItemIcon } from '@/components/ui/item-icon'
import { Button } from '@/components/ui/button'
import { SectionHeader } from '@/components/ui/section-header'
import { Spinner } from '@/components/ui/spinner'
import { EmptyState } from '@/components/ui/empty-state'
import type { ThemeColor } from '@/lib/color/theme-color'
import { themeColorToHex } from '@/lib/color/theme-color'
import { emptyCanvasBody } from '@/lib/canvas/canvas-body'
import { DEFAULT_ANNOTATION_COLOR } from '@/lib/canvas/annotation-style'
import { isTextTool } from '@/lib/canvas/annotation-tools'
import type { MapEvents } from '@/types/map.types'
import {
  type Canvas,
  type CanvasAnnotation,
} from '@/types/canvas.types'
import { FocusIcon, LinkIcon } from 'lucide-vue-next'

const props = defineProps<{ token: string }>()

const { t } = useI18n()
const canvasesService = useCanvasesService()
const camera = useCanvasCamera()

const canvas = ref<Canvas | null>(null)
const loading = ref(true)

;(async () => {
  canvas.value = await canvasesService.fetchPublicCanvas(props.token)
  loading.value = false
  if (canvas.value?.body) camera.open(canvas.value.body)
})()

const body = computed(() => canvas.value?.body ?? emptyCanvasBody())

useCanvasRendering(
  computed(() =>
    canvas.value ? [{ id: canvas.value.id, body: body.value }] : [],
  ),
  { key: 'public-canvas' },
)

const picking = useCanvasPicking({
  key: 'public-canvas',
  canvas: () => (canvas.value ? { id: canvas.value.id, body: body.value } : null),
  hover: true,
})
const inspection = useCanvasInspection()

function findMark(id: string) {
  return (body.value.annotations ?? []).find(mark => mark.id === id)
}

// Listened to rather than overridden: a place on the basemap still opens.
function onMapClick(event: MapEvents['click']) {
  if (event.poi) return
  const position = [event.lngLat.lng, event.lngLat.lat]
  const pick = picking.pickAt(position)
  if (pick?.kind === 'feature') inspection.inspect(pick)
  else if (pick?.kind === 'mark') {
    const mark = findMark(pick.id)
    // Text and notes already say everything on the map.
    if (mark && !isTextTool(mark.tool)) inspection.inspectMark(mark, position)
    else inspection.close()
  } else inspection.close()
}
mapEventBus.on('click', onMapClick)
onScopeDispose(() => mapEventBus.off('click', onMapClick))

useHotkeys({
  key: 'esc',
  preventDefault: false,
  handler: () => inspection.close(),
})

const layers = computed(() => body.value.layers)

/** Marks someone named are the ones worth listing for a reader. */
const namedMarks = computed(() =>
  (body.value.annotations ?? []).filter(
    mark => mark.label && mark.visible !== false,
  ),
)

function showMark(mark: CanvasAnnotation) {
  camera.frameAnnotation(mark)
  if (isTextTool(mark.tool)) inspection.close()
  else inspection.inspectMark(mark, mark.positions[0])
}

function markColor(mark: CanvasAnnotation) {
  return themeColorToHex(mark.color ?? DEFAULT_ANNOTATION_COLOR)
}
</script>

<template>
  <DetailPanelLayout>
    <template #title>
      <div class="flex items-center gap-2 min-w-0">
        <ItemIcon
          v-if="canvas"
          :icon="canvas.icon ?? 'MapIcon'"
          :color="(canvas.iconColor as ThemeColor) ?? 'iris'"
          size="sm"
        />
        <div class="min-w-0">
          <h4 class="text-base font-semibold truncate">
            {{ canvas?.name || t('canvases.dialog.namePlaceholder') }}
          </h4>
          <p class="text-xs text-muted-foreground truncate">
            {{ canvas?.description || t('canvases.public.subtitle') }}
          </p>
        </div>
      </div>
    </template>

    <template v-if="canvas" #actions>
      <Button
        variant="ghost"
        size="icon"
        class="size-8"
        :title="t('canvases.public.recenter')"
        :aria-label="t('canvases.public.recenter')"
        @click="camera.frame(body)"
      >
        <FocusIcon class="size-4" />
      </Button>
    </template>

    <div v-if="loading" class="py-12 flex justify-center">
      <Spinner />
    </div>

    <div v-else-if="!canvas" class="py-12">
      <EmptyState
        :icon="LinkIcon"
        :title="t('canvases.public.gone.title')"
        :description="t('canvases.public.gone.description')"
      />
    </div>

    <div v-else class="space-y-5">
      <section v-if="namedMarks.length" class="space-y-1">
        <SectionHeader :title="t('canvases.public.marks')" />
        <button
          v-for="mark in namedMarks"
          :key="mark.id"
          type="button"
          class="w-full flex items-center gap-2.5 rounded-md px-2 py-1.5 text-left hover:bg-accent transition-colors"
          @click="showMark(mark)"
        >
          <span
            class="size-2.5 shrink-0 rounded-full"
            :style="{ background: markColor(mark) }"
          />
          <span class="min-w-0 flex-1 text-sm truncate">{{ mark.label }}</span>
          <span class="shrink-0 text-xs text-muted-foreground">
            {{ t(`canvases.toolbar.tools.${mark.tool}`) }}
          </span>
        </button>
      </section>

      <section v-if="layers.length" class="space-y-1.5">
        <SectionHeader :title="t('canvases.public.layers')" />
        <CanvasLayerRow
          v-for="layer in layers"
          :key="layer.id"
          :layer="layer"
          readonly
        />
      </section>
    </div>

    <CanvasFeaturePopup
      :inspected="inspection.inspected.value"
      @close="inspection.close"
    />
    <CanvasLegend :body="canvas?.body" />
  </DetailPanelLayout>
</template>
