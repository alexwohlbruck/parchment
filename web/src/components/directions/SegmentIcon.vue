<script setup lang="ts">
import { computed } from 'vue'
import { getSegmentIcon } from '@/components/directions/travel-mode-icons'

const props = withDefaults(
  defineProps<{
    mode: string
    routeType?: string
    /** GTFS hex without '#'; when set it replaces `colorClass`. */
    lineColor?: string | null
    lineTextColor?: string | null
    /** Background class used when the segment has no line colour. */
    colorClass?: string
    size?: 'sm' | 'md'
  }>(),
  { size: 'md' },
)

const lineStyle = computed(() =>
  props.lineColor
    ? { background: `#${props.lineColor}`, color: props.lineTextColor ? `#${props.lineTextColor}` : undefined }
    : undefined,
)
</script>

<template>
  <div
    class="flex shrink-0 items-center justify-center rounded-full text-white"
    :class="[size === 'sm' ? 'size-[22px]' : 'size-7', !lineColor && colorClass]"
    :style="lineStyle"
  >
    <component :is="getSegmentIcon(mode, routeType)" :class="size === 'sm' ? 'size-3' : 'size-3.5'" />
  </div>
</template>
