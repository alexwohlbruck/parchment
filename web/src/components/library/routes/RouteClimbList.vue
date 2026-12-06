<script setup lang="ts">
import { useUnits } from '@/composables/useUnits'
import { SectionHeader } from '@/components/ui/section-header'
import type { Climb } from '@/lib/directions/climbs'

defineProps<{
  climbs: Climb[]
  selected: number | null
}>()

const emit = defineEmits<{ select: [index: number] }>()

const { formatDistance, formatElevation } = useUnits()

const categoryLabel = (climb: Climb) => (climb.category === 'HC' ? 'HC' : climb.category ? `Cat ${climb.category}` : null)
</script>

<template>
  <section class="space-y-1">
    <SectionHeader title="Climbs" :count="climbs.length" />
    <ul class="-mx-1.5">
      <li v-for="(climb, index) in climbs" :key="climb.startDistance">
        <button
          type="button"
          class="w-full flex items-center gap-3 rounded-md px-1.5 py-1.5 text-left transition-colors hover:bg-muted/60"
          :class="selected === index && 'bg-muted'"
          :aria-pressed="selected === index"
          @click="emit('select', index)"
        >
          <div class="min-w-0 flex-1">
            <div class="text-sm font-medium tabular-nums truncate">
              {{ formatDistance(climb.length) }} at {{ climb.averageGrade.toFixed(1) }}%
            </div>
            <div class="text-xs text-muted-foreground tabular-nums truncate">
              +{{ formatElevation(climb.gain) }}
              <span class="mx-0.5">·</span>
              up to {{ Math.round(climb.maxGrade) }}%
              <span class="mx-0.5">·</span>
              at {{ formatDistance(climb.startDistance) }}
            </div>
          </div>
          <span
            v-if="categoryLabel(climb)"
            class="shrink-0 rounded px-1.5 py-0.5 text-[11px] font-medium tabular-nums bg-muted text-muted-foreground"
            :class="selected === index && 'bg-background text-foreground'"
          >
            {{ categoryLabel(climb) }}
          </span>
        </button>
      </li>
    </ul>
  </section>
</template>
