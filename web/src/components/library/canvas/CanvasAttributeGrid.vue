<script setup lang="ts">
/** The rows of a data layer's table; see `CanvasAttributeTable`. */
import { useI18n } from 'vue-i18n'
import type { AttributeColumn, AttributeRow } from '@/lib/canvas/attribute-table'

defineProps<{
  columns: AttributeColumn[]
  rows: AttributeRow[]
  activeIndex?: number | null
}>()
const emit = defineEmits<{ select: [index: number] }>()

const { t } = useI18n()
</script>

<template>
  <table class="w-full text-xs">
    <thead class="sticky top-0 bg-inherit">
      <tr class="border-b">
        <th
          v-for="column in columns"
          :key="column.key"
          class="px-3 py-1.5 text-left font-medium text-muted-foreground whitespace-nowrap"
        >
          {{ column.label }}
        </th>
      </tr>
    </thead>
    <tbody>
      <tr
        v-for="row in rows"
        :key="row.index"
        class="border-b last:border-0 cursor-pointer hover:bg-accent/60"
        :class="row.index === activeIndex && 'bg-primary/5'"
        @click="emit('select', row.index)"
      >
        <td
          v-for="(cell, column) in row.cells"
          :key="column"
          class="px-3 py-1.5 max-w-56 truncate"
          :class="cell?.kind === 'number' && 'tabular-nums text-right'"
          :title="cell?.text"
        >
          {{ cell?.text ?? '' }}
        </td>
      </tr>
    </tbody>
  </table>
  <p v-if="!rows.length" class="px-3 py-6 text-center text-xs text-muted-foreground">
    {{ t('canvases.table.empty') }}
  </p>
</template>
