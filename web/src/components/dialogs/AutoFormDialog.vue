<script setup lang="ts">
import DialogFrame from './DialogFrame.vue'
import { AutoForm } from '@/components/ui/auto-form'
import type { AutoFormDialogOptions } from '@/types/app.types'

interface Props extends AutoFormDialogOptions {
  loading?: boolean
}
const props = defineProps<Props>()

const emit = defineEmits<{
  (e: 'submit', payload: Record<string, unknown> | null): void
}>()
</script>

<template>
  <DialogFrame
    :title="props.title"
    :description="props.description"
    :cancel-text="props.cancelText"
    :continue-text="props.continueText"
    :loading="props.loading"
    form-id="autoform"
    @dismiss="emit('submit', null)"
  >
    <AutoForm
      id="autoform"
      :schema="props.schema"
      :initial-values="props.initialValues"
      :field-config="props.fieldConfig"
      @submit="emit('submit', $event)"
      class="space-y-3"
    />
  </DialogFrame>
</template>
