<script setup lang="ts">
import { Spinner } from '@/components/ui/spinner'
import type { TileStatus } from '@/lib/dashboard/tile-status'

defineProps<{ status: TileStatus }>()

const RADIUS = 8
const CIRCUMFERENCE = 2 * Math.PI * RADIUS
</script>

<template>
  <span class="ml-auto flex size-5 shrink-0 items-center justify-center text-primary" aria-hidden="true">
    <svg v-if="status.indicator === 'progress'" viewBox="0 0 20 20" class="size-5 -rotate-90">
      <circle cx="10" cy="10" :r="RADIUS" fill="none" stroke="currentColor" stroke-width="2.5" class="opacity-20" />
      <circle
        cx="10"
        cy="10"
        :r="RADIUS"
        fill="none"
        stroke="currentColor"
        stroke-width="2.5"
        stroke-linecap="round"
        :stroke-dasharray="CIRCUMFERENCE"
        :stroke-dashoffset="CIRCUMFERENCE * (1 - (status.percent ?? 0) / 100)"
        class="transition-[stroke-dashoffset] duration-500"
      />
    </svg>
    <Spinner v-else-if="status.indicator === 'spinner'" size="icon" class="text-muted-foreground" />
    <span v-else-if="status.indicator === 'live'" class="relative flex size-2">
      <span class="absolute inline-flex size-full animate-ping rounded-full bg-primary opacity-60 motion-reduce:animate-none" />
      <span class="relative inline-flex size-2 rounded-full bg-primary" />
    </span>
    <span v-else-if="status.indicator === 'dot'" class="size-2 rounded-full bg-primary" />
  </span>
</template>
