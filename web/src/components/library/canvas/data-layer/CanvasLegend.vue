<script setup lang="ts">
/**
 * What the colours on the map mean, for every data layer that's showing.
 * Folds down to a single chip so it never covers more map than it must.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useStorage } from '@vueuse/core'
import { ChevronDownIcon } from 'lucide-vue-next'
import { themeColorToHex } from '@/lib/color/theme-color'
import { defaultStyleFor } from '@/lib/canvas/data-presets'
import { dataLegend, visibleDataLayers } from '@/lib/canvas/data-style/legend'
import type { CanvasBody, CanvasDataRender } from '@/types/canvas.types'

const props = defineProps<{ body: CanvasBody | null | undefined }>()

const { t, locale } = useI18n()

// Folded by default on a phone, where the map is the scarce part.
const collapsed = useStorage(
  'parchment-canvas-legend-collapsed',
  typeof window !== 'undefined' && window.innerWidth < 768,
)

const entries = computed(() =>
  props.body
    ? visibleDataLayers(props.body).map(layer => ({
        id: layer.id,
        name: layer.name,
        render: layer.render,
        legend: dataLegend(
          layer,
          defaultStyleFor(layer.render).color!,
          color => themeColorToHex(color),
          locale.value,
        ),
      }))
    : [],
)

const SWATCH: Record<CanvasDataRender, string> = {
  points: 'size-2.5 rounded-full ring-1 ring-white/80',
  lines: 'h-[3px] w-3 rounded-full',
  shapes: 'size-3 rounded-[3px]',
  heatmap: 'size-3 rounded-[3px]',
}
</script>

<template>
  <Teleport v-if="entries.length" to="body">
  <div
    class="fixed z-[35] left-3 top-16 md:left-auto md:top-auto md:bottom-3 md:right-16 pointer-events-auto w-max max-w-[min(15rem,calc(100vw-2rem))] rounded-lg border bg-background/95 text-xs shadow-sm backdrop-blur"
  >
    <button
      class="flex w-full items-center gap-1.5 px-2.5 py-1.5 font-medium"
      :aria-expanded="!collapsed"
      @click="collapsed = !collapsed"
    >
      {{ t('canvases.legend.title') }}
      <ChevronDownIcon
        class="ml-auto size-3.5 text-muted-foreground transition-transform"
        :class="collapsed && '-rotate-90'"
      />
    </button>
    <div
      v-if="!collapsed"
      class="max-h-[40vh] space-y-2.5 overflow-y-auto px-2.5 pb-2.5"
    >
      <section v-for="entry in entries" :key="entry.id" class="min-w-0">
        <div
          v-if="entry.legend.kind === 'simple'"
          class="flex items-center gap-2"
        >
          <span
            class="shrink-0"
            :class="SWATCH[entry.render]"
            :style="{ background: entry.legend.color }"
          />
          <span class="truncate">{{ entry.name }}</span>
        </div>

        <template v-else>
          <p class="truncate">
            {{ entry.name }}
            <span
              v-if="entry.legend.kind !== 'heatmap'"
              class="text-muted-foreground"
            >
              · {{ entry.legend.property }}
            </span>
          </p>

          <div v-if="entry.legend.kind === 'heatmap'" class="mt-1">
            <div
              class="h-2 rounded-full"
              :style="{
                background: `linear-gradient(to right, ${entry.legend.stops.join(', ')})`,
              }"
            />
            <div class="mt-0.5 flex justify-between text-muted-foreground">
              <span>{{ t('canvases.legend.fewer') }}</span>
              <span>{{ t('canvases.legend.more') }}</span>
            </div>
          </div>

          <ul v-else class="mt-1 space-y-0.5">
            <li
              v-for="item in entry.legend.items"
              :key="item.label"
              class="flex items-center gap-2"
            >
              <span class="flex w-3 shrink-0 justify-center">
                <span :class="SWATCH[entry.render]" :style="{ background: item.color }" />
              </span>
              <span
                class="truncate text-muted-foreground"
                :class="entry.legend.kind === 'value' && 'tabular-nums'"
              >
                {{ item.label }}
              </span>
            </li>
            <li
              v-if="entry.legend.kind === 'category' && entry.legend.other"
              class="flex items-center gap-2"
            >
              <span class="flex w-3 shrink-0 justify-center">
                <span
                  :class="SWATCH[entry.render]"
                  :style="{ background: entry.legend.other }"
                />
              </span>
              <span class="text-muted-foreground">{{ t('canvases.legend.other') }}</span>
            </li>
          </ul>
        </template>
      </section>
    </div>
  </div>
  </Teleport>
</template>
