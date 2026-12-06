<script setup lang="ts">
import { computed } from 'vue'
import { getGtfsVehicleIcon } from '@/components/directions/travel-mode-icons'

const props = withDefaults(
  defineProps<{
    routeType?: number | null
    /** CSS colours, the route's own. */
    color: string
    textColor: string
    /** `marker` draws the white-ringed dot that rides the stop spine. */
    variant?: 'inline' | 'marker'
  }>(),
  { variant: 'inline' },
)

const icon = computed(() => getGtfsVehicleIcon(props.routeType))
</script>

<template>
  <div
    class="flex shrink-0 items-center justify-center rounded-full"
    :class="variant === 'marker' ? 'size-[22px] border-2 border-white' : 'size-5'"
    :style="{ background: color, boxShadow: variant === 'marker' ? '0 1px 4px rgba(0,0,0,0.3)' : undefined }"
  >
    <component :is="icon" class="size-3" :style="{ color: textColor }" />
  </div>
</template>
