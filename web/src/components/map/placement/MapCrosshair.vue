<script setup lang="ts">
import { PlusIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import type { Point2D } from '@/lib/measure/measure'

defineProps<{
  container: HTMLElement | null
  point: Point2D | null
  label: string
  disabled?: boolean
  /** Where the dashed guide to the crosshair starts; not counted in any readout. */
  guideFrom?: Point2D | null
  /** Secondary where the panel already has a primary action, such as Save. */
  variant?: 'default' | 'secondary'
}>()

defineEmits<{ place: [] }>()

const ARM = 12
</script>

<template>
  <Teleport v-if="container && point" :to="container">
    <svg
      class="pointer-events-none absolute inset-0 z-[1] size-full overflow-visible"
      aria-hidden="true"
    >
      <line
        v-if="guideFrom"
        :x1="guideFrom.x"
        :y1="guideFrom.y"
        :x2="point.x"
        :y2="point.y"
        stroke="#6b7280"
        stroke-width="2"
        stroke-dasharray="6 5"
        stroke-linecap="round"
      />
      <g
        :transform="`translate(${point.x} ${point.y})`"
        stroke-linecap="round"
        class="drop-shadow-[0_1px_1.5px_rgb(0_0_0/0.35)]"
      >
        <path
          :d="`M${-ARM} 0H${ARM}M0 ${-ARM}V${ARM}`"
          class="stroke-background"
          stroke-width="4"
        />
        <path
          :d="`M${-ARM} 0H${ARM}M0 ${-ARM}V${ARM}`"
          class="stroke-foreground"
          stroke-width="2"
        />
      </g>
    </svg>
  </Teleport>

  <Button class="h-10 w-full gap-1.5" :variant="variant ?? 'default'" :disabled="disabled" @click="$emit('place')">
    <PlusIcon class="size-4" />
    {{ label }}
  </Button>
</template>
