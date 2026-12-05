<script setup lang="ts">
/**
 * A clicked feature's properties, in a small card hung above the point that
 * was clicked. Follows the map as it moves, and stays on screen near the edges.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useElementSize } from '@vueuse/core'
import { XIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { useMapAnchor } from '@/composables/canvas/useMapAnchor'
import type { Inspected } from '@/composables/canvas/useCanvasInspection'

const props = defineProps<{ inspected: Inspected | null }>()
const emit = defineEmits<{ close: [] }>()

const { t } = useI18n()

const GAP = 12
const EDGE = 8

const { container, point, visible } = useMapAnchor(
  () => props.inspected?.position ?? null,
)

const card = ref<HTMLElement | null>(null)
const size = useElementSize(card, undefined, { box: 'border-box' })

/** Above the point when it fits, below it when it doesn't; never off an edge. */
const placement = computed(() => {
  const at = point.value
  if (!at) return null
  const w = size.width.value
  const h = size.height.value
  const area = visible.value
  const left = area.x + EDGE
  const right = area.x + area.width - w - EDGE
  const x = Math.min(Math.max(at.x - w / 2, left), Math.max(left, right))
  const above = at.y - h - GAP >= area.y + EDGE
  const y = above
    ? at.y - h - GAP
    : Math.min(at.y + GAP, area.y + area.height - h - EDGE)
  return { x, y }
})
</script>

<template>
  <Teleport v-if="container" :to="container">
    <Transition
      enter-active-class="transition duration-150 ease-out"
      leave-active-class="transition duration-100 ease-in"
      enter-from-class="opacity-0 translate-y-1"
      leave-to-class="opacity-0"
    >
      <div
        v-if="inspected && placement"
        class="absolute left-0 top-0 z-20"
        :style="{ transform: `translate3d(${placement.x}px, ${placement.y}px, 0)` }"
      >
        <div
          ref="card"
          role="dialog"
          :aria-label="inspected.title"
          class="w-64 max-w-[calc(100vw-2rem)] rounded-lg border bg-popover text-popover-foreground shadow-lg"
        >
          <div class="flex items-start gap-2 pl-3 pr-1.5 pt-2 pb-2">
            <div class="min-w-0 flex-1 pt-0.5">
              <p class="text-sm font-medium leading-snug break-words line-clamp-2">
                {{ inspected.title }}
              </p>
              <p
                v-if="inspected.source"
                class="text-xs text-muted-foreground truncate"
              >
                {{ inspected.source }}
              </p>
            </div>
            <Button
              variant="ghost"
              size="icon"
              class="size-6 shrink-0 text-muted-foreground"
              :aria-label="t('canvases.inspect.close')"
              @click="emit('close')"
            >
              <XIcon class="size-3.5" />
            </Button>
          </div>

          <dl
            v-if="inspected.rows.length"
            class="border-t px-3 py-1.5 max-h-64 overflow-y-auto overscroll-contain"
          >
            <div
              v-for="row in inspected.rows"
              :key="row.key"
              class="flex items-baseline gap-3 py-1 text-xs"
            >
              <dt class="w-24 shrink-0 truncate text-muted-foreground" :title="row.label">
                {{ row.label }}
              </dt>
              <dd
                class="min-w-0 flex-1 text-right break-words"
                :class="row.value.kind === 'number' && 'tabular-nums'"
              >
                <a
                  v-if="row.value.kind === 'link'"
                  :href="row.value.href"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="text-primary hover:underline break-all"
                >
                  {{ row.value.text }}
                </a>
                <template v-else>{{ row.value.text }}</template>
              </dd>
            </div>
          </dl>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>
