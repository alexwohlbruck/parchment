<script setup lang="ts">
import ManeuverIcon from '@/components/directions/ManeuverIcon.vue'
import { maneuverKind } from '@/lib/directions/maneuver'
import type { RouteInstruction } from '@/types/directions.types'

withDefaults(
  defineProps<{
    instruction: RouteInstruction
    text: string
    distance?: string
    as?: 'div' | 'li' | 'button'
  }>(),
  { as: 'div' },
)
</script>

<template>
  <component :is="as" class="flex items-center gap-3.5">
    <ManeuverIcon :kind="maneuverKind(instruction)" :exit="instruction.exitNumber" class="size-6 shrink-0" />
    <span class="min-w-0 flex-1 text-[15px] leading-snug">{{ text }}</span>
    <span v-if="distance" class="shrink-0 text-sm text-muted-foreground tabular-nums">{{ distance }}</span>
  </component>
</template>
