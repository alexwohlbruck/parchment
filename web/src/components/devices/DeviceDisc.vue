<script setup lang="ts">
import { computed } from 'vue'
import { SmartphoneIcon, TabletIcon } from 'lucide-vue-next'
import type { DeviceFormFactor } from '@/types/devices.types'

const props = withDefaults(
  defineProps<{
    formFactor: DeviceFormFactor
    fresh: boolean
    /** 0–100, drawn as a ring around the disc. */
    battery?: number | null
    size?: number
  }>(),
  { battery: null, size: 40 },
)

const RING = 2
const radius = computed(() => props.size / 2 - RING / 2)
const circumference = computed(() => 2 * Math.PI * radius.value)
</script>

<template>
  <div class="relative shrink-0" :style="{ width: `${size}px`, height: `${size}px` }">
    <svg
      v-if="battery != null"
      class="absolute inset-0 -rotate-90"
      :width="size"
      :height="size"
      aria-hidden="true"
    >
      <circle
        :cx="size / 2"
        :cy="size / 2"
        :r="radius"
        fill="none"
        class="stroke-muted"
        :stroke-width="RING"
      />
      <circle
        :cx="size / 2"
        :cy="size / 2"
        :r="radius"
        fill="none"
        :class="battery <= 20 ? 'stroke-destructive' : 'stroke-forest-500'"
        :stroke-width="RING"
        stroke-linecap="round"
        :stroke-dasharray="circumference"
        :stroke-dashoffset="circumference * (1 - battery / 100)"
      />
    </svg>
    <div
      class="absolute flex items-center justify-center rounded-full"
      :class="fresh ? 'bg-foreground text-background' : 'bg-muted text-muted-foreground'"
      :style="{ inset: `${RING + 1}px` }"
    >
      <component
        :is="formFactor === 'tablet' ? TabletIcon : SmartphoneIcon"
        :style="{ width: `${size * 0.45}px`, height: `${size * 0.45}px` }"
      />
    </div>
  </div>
</template>
