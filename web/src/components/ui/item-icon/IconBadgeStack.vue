<script setup lang="ts">
import { computed } from 'vue'
import ItemIcon from './ItemIcon.vue'
import type { IconBadge } from '@/types/app.types'

const MAX_BADGES = 3

const props = defineProps<{
  /** Front first; extras fan out behind it. */
  badges: IconBadge[]
}>()

const fanned = computed(() =>
  props.badges
    .slice(0, MAX_BADGES)
    .map((badge, depth) => ({
      badge,
      style: {
        zIndex: MAX_BADGES - depth,
        transform: `translate(${-5 * depth}px, ${-depth}px) rotate(${-16 * depth}deg)`,
      },
    }))
    .reverse(),
)
</script>

<template>
  <span class="pointer-events-none absolute -right-1 -bottom-1 z-10 size-4">
    <ItemIcon
      v-for="({ badge, style }, index) in fanned"
      :key="index"
      :icon="badge.icon"
      :icon-pack="badge.iconPack"
      :color="badge.color"
      size="2xs"
      class="absolute inset-0 origin-bottom ring-2 ring-background"
      :style="style"
    />
  </span>
</template>
