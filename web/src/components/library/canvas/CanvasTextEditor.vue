<script setup lang="ts">
/**
 * Typing a text mark or a note straight onto the map, where it will sit.
 *
 * Text takes one Enter to finish (Shift+Enter for a new line); a note is
 * several lines by nature, so Enter breaks a line and ⌘⏎ or a click away
 * finishes it.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMapAnchor } from '@/composables/canvas/useMapAnchor'
import { annotationStyle } from '@/lib/canvas/annotation-style'
import type { CanvasAnnotation } from '@/types/canvas.types'

const props = defineProps<{ annotation: CanvasAnnotation }>()
const emit = defineEmits<{ commit: [text: string] }>()

const { t } = useI18n()

const { container, point: anchor, visible } = useMapAnchor(() => props.annotation.positions[0] ?? null)

/** A note's card hangs right of its point; near the edge it shifts back in. */
const NOTE_WIDTH = 224
const point = computed(() => {
  const at = anchor.value
  if (!at || !isNote.value) return at
  const right = visible.value.x + visible.value.width - NOTE_WIDTH - 8
  return { x: Math.min(at.x, right), y: at.y }
})

const text = ref(props.annotation.label ?? '')
const field = ref<HTMLTextAreaElement | null>(null)
const isNote = computed(() => props.annotation.tool === 'note')
const fontSize = computed(() => annotationStyle(props.annotation).labelSize)
const rows = computed(() => Math.max(1, text.value.split('\n').length))

let done = false
function commit() {
  if (done) return
  done = true
  emit('commit', text.value.trim())
}

function onKeydown(event: KeyboardEvent) {
  event.stopPropagation()
  if (event.key === 'Escape') {
    event.preventDefault()
    commit()
    return
  }
  if (event.key !== 'Enter') return
  const finishes = isNote.value ? event.metaKey || event.ctrlKey : !event.shiftKey
  if (!finishes) return
  event.preventDefault()
  commit()
}

// The field only exists once the map can place it, which may be after mount.
watch(field, el => {
  el?.focus()
  el?.select()
})
</script>

<template>
  <Teleport v-if="container" :to="container">
    <div
      v-if="point"
      class="absolute left-0 top-0 z-20"
      :style="{ transform: `translate3d(${point.x}px, ${point.y}px, 0)` }"
    >
      <textarea
        ref="field"
        v-model="text"
        :rows="rows"
        :placeholder="t(isNote ? 'canvases.annotations.notePlaceholder' : 'canvases.annotations.textPlaceholder')"
        :aria-label="t('canvases.annotations.text')"
        class="block resize-none rounded-md border border-primary bg-popover text-popover-foreground shadow-lg outline-none ring-2 ring-primary/20 placeholder:text-muted-foreground"
        :class="
          isNote
            ? ['w-56 px-2.5 py-2 leading-snug', point.y < 140 ? 'mt-3' : '-translate-y-full -mt-3']
            : 'w-48 -translate-x-1/2 -translate-y-1/2 px-2 py-1 text-center font-semibold leading-tight'
        "
        :style="{ fontSize: `${fontSize}px` }"
        @keydown="onKeydown"
        @blur="commit"
        @pointerdown.stop
      />
    </div>
  </Teleport>
</template>
