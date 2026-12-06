<script setup lang="ts">
import StationRouteBullet from '@/components/transit/bullets/StationRouteBullet.vue'
import type { TransitDeparture } from '@/types/place.types'

withDefaults(
  defineProps<{
    route: Omit<TransitDeparture['route'], 'agencyId'>
    lat?: number
    lng?: number
    interactive?: boolean
  }>(),
  { interactive: true },
)
</script>

<template>
  <component
    :is="interactive ? 'button' : 'div'"
    :type="interactive ? 'button' : undefined"
    class="flex items-center gap-2 text-left"
    :class="interactive && 'group/route cursor-pointer'"
  >
    <StationRouteBullet
      :route="route"
      :lat="lat"
      :lng="lng"
      class="group-hover/route:ring-2 ring-offset-1 ring-foreground/20 transition-shadow"
    />
    <span class="text-sm text-muted-foreground truncate group-hover/route:text-foreground transition-colors">
      {{ route.longName || route.shortName }}
    </span>
    <slot />
  </component>
</template>
