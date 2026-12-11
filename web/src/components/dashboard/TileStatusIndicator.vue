<script setup lang="ts">
import { Spinner } from '@/components/ui/spinner'
import type { TileStatus } from '@/lib/dashboard/tile-status'

defineProps<{ status: TileStatus }>()
</script>

<template>
  <span
    v-if="status.indicator === 'spinner'"
    class="absolute -top-1.5 -right-1.5 flex size-4 items-center justify-center rounded-full bg-card"
    aria-hidden="true"
  >
    <Spinner size="icon" class="size-3 text-muted-foreground" />
  </span>
  <span
    v-else-if="status.indicator === 'live' || status.indicator === 'dot'"
    class="absolute -top-1 -right-1 flex size-3 rounded-full ring-2 ring-card"
    aria-hidden="true"
  >
    <span
      v-if="status.indicator === 'live'"
      class="absolute inline-flex size-full animate-ping rounded-full bg-primary opacity-60 motion-reduce:animate-none"
    />
    <span class="relative inline-flex size-3 rounded-full bg-primary" />
  </span>
</template>
