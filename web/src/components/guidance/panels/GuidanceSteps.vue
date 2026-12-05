<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import StepRow from '@/components/guidance/StepRow.vue'
import { maneuverKind } from '@/lib/directions/maneuver'
import { bannerDistance } from '@/lib/guidance/guidance-display'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { richInstruction } from '@/lib/guidance/instructions/rich-instruction'
import { actionText, stepText } from '@/lib/guidance/instructions/instruction-text'
import { useGuidanceContext } from '@/components/guidance/guidance-context'

const { t } = useI18n()
const guidance = useGuidanceStore()
const { metric } = useGuidanceContext()

const texts = computed(() => {
  const route = guidance.route
  if (!route) return []
  return route.steps.map(step =>
    guidance.richGuidance && maneuverKind(step.instruction) !== 'arrive'
      ? actionText(richInstruction(route, step, { from: step.startDistance, speed: 0 }), t)
      : stepText(step.instruction, t),
  )
})

const upcoming = computed(() => {
  const route = guidance.route
  const s = guidance.progress?.puck.s ?? 0
  if (!route) return []
  return route.steps
    .filter(step => step.startDistance > s)
    .map(step => ({ step, text: texts.value[step.index], distance: bannerDistance(step.startDistance - s, metric.value) }))
})
</script>

<template>
  <ol class="divide-y">
    <StepRow
      v-for="{ step, text, distance } in upcoming"
      :key="step.index"
      as="li"
      class="py-3"
      :instruction="step.instruction"
      :text="text"
      :distance="`${distance.value} ${t(`guidance.units.${distance.unit}`)}`"
    />
  </ol>
</template>
