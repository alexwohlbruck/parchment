<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import StepRow from '@/components/guidance/StepRow.vue'
import { stepText } from '@/lib/guidance/instructions/instruction-text'
import { useDistanceLabel } from '@/composables/guidance/useDistanceLabel'
import { useRoutePreviewStore } from '@/stores/guidance/route-preview.store'

const props = defineProps<{ metric: boolean }>()
const { t } = useI18n()
const distanceLabel = useDistanceLabel(() => props.metric)
const preview = useRoutePreviewStore()
const list = ref<HTMLElement | null>(null)

watch(
  () => preview.stepIndex,
  async index => {
    await nextTick()
    list.value?.querySelector(`[data-step="${index}"]`)?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  },
)
</script>

<template>
  <ol ref="list" class="space-y-0.5">
    <li v-for="step in preview.steps" :key="step.index" :data-step="step.index">
      <StepRow
        as="button"
        type="button"
        class="w-full rounded-2xl px-3 py-2.5 text-left transition-colors hover:bg-muted/60"
        :class="{ 'bg-muted': step.index === preview.stepIndex }"
        :instruction="step.instruction"
        :text="stepText(step.instruction, t)"
        :distance="step.index > 0 ? distanceLabel(step.startDistance) : undefined"
        @click="preview.select(step.index)"
      />
    </li>
  </ol>
</template>
