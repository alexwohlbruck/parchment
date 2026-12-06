<script setup lang="ts">
/**
 * A data layer's features as a table, over the bottom of the map on a wide
 * screen and in a sheet on a phone. Picking a row flies to that feature.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { SearchIcon, XIcon } from 'lucide-vue-next'
import ResponsiveDialog from '@/components/responsive/ResponsiveDialog.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useResponsive } from '@/composables/useResponsive'
import { useMapAnchor } from '@/composables/canvas/useMapAnchor'
import CanvasAttributeGrid from './CanvasAttributeGrid.vue'
import { attributeColumns, attributeRows } from '@/lib/canvas/attribute-table'
import type { CanvasDataLayer } from '@/types/canvas.types'

const props = defineProps<{
  layer: CanvasDataLayer | null
  /** The feature last picked, so its row stays marked. */
  activeIndex?: number | null
}>()

const emit = defineEmits<{ close: []; select: [index: number] }>()

const { t, locale } = useI18n()
const { isMobileScreen } = useResponsive()
const { container, visible } = useMapAnchor(null)

/** Over the uncovered map only, so no sheet hides its first columns. */
const placement = computed(() => ({
  left: `${visible.value.x + 12}px`,
  width: `${Math.max(0, visible.value.width - 24)}px`,
  bottom: '12px',
}))

const query = ref('')
watch(
  () => props.layer?.id,
  () => (query.value = ''),
)

const features = computed(() => props.layer?.data.features ?? [])
const columns = computed(() => attributeColumns(features.value))
const rows = computed(() =>
  attributeRows(features.value, columns.value, query.value, locale.value),
)

const open = computed({
  get: () => !!props.layer,
  set: value => {
    if (!value) emit('close')
  },
})

const count = computed(() =>
  query.value
    ? t('canvases.table.matching', { count: rows.value.length, total: features.value.length })
    : t('canvases.table.count', { count: features.value.length }),
)
</script>

<template>
  <ResponsiveDialog
    v-if="isMobileScreen"
    v-model:open="open"
    :title="layer?.name ?? ''"
    :description="count"
    no-padding
  >
    <div class="px-4 pb-2">
      <div class="relative">
        <SearchIcon class="absolute left-2.5 top-1/2 -translate-y-1/2 size-3.5 text-muted-foreground" />
        <Input v-model="query" class="h-8 pl-8 text-sm" :placeholder="t('canvases.table.search')" />
      </div>
    </div>
    <div class="overflow-auto max-h-[60vh] bg-background">
      <CanvasAttributeGrid
        :columns="columns"
        :rows="rows"
        :active-index="activeIndex"
        @select="index => emit('select', index)"
      />
    </div>
  </ResponsiveDialog>

  <Teleport v-else-if="container && layer" :to="container">
    <div
      :style="placement"
      class="absolute z-20 rounded-lg border bg-popover text-popover-foreground shadow-lg overflow-hidden flex flex-col max-h-[40%]"
      role="region"
      :aria-label="layer.name"
    >
      <div class="flex items-center gap-2 px-3 py-1.5 border-b">
        <p class="text-sm font-medium truncate">{{ layer.name }}</p>
        <span class="text-xs text-muted-foreground whitespace-nowrap">{{ count }}</span>
        <div class="relative ml-auto w-56">
          <SearchIcon class="absolute left-2 top-1/2 -translate-y-1/2 size-3.5 text-muted-foreground" />
          <Input v-model="query" class="h-7 pl-7 text-xs" :placeholder="t('canvases.table.search')" />
        </div>
        <Button
          variant="ghost"
          size="icon"
          class="size-7 shrink-0 text-muted-foreground"
          :aria-label="t('canvases.inspect.close')"
          @click="emit('close')"
        >
          <XIcon class="size-3.5" />
        </Button>
      </div>
      <div class="overflow-auto min-h-0 bg-popover">
        <CanvasAttributeGrid
          :columns="columns"
          :rows="rows"
          :active-index="activeIndex"
          @select="index => emit('select', index)"
        />
      </div>
    </div>
  </Teleport>
</template>
