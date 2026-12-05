<script setup lang="ts">
import DialogFrame from './DialogFrame.vue'
import type { ConfirmDialogOptions } from '@/types/app.types'

interface Props extends ConfirmDialogOptions {
  loading?: boolean
}

const props = defineProps<Props>()

const emit = defineEmits<{
  (e: 'submit', payload: boolean): void
}>()
</script>

<template>
  <DialogFrame
    alert
    :title="props.title"
    :description="props.description"
    :cancel-text="props.cancelText"
    :continue-text="props.continueText"
    :destructive="props.destructive"
    :loading="props.loading"
    content-class="p-6"
    @continue="emit('submit', true)"
    @dismiss="emit('submit', false)"
  >
    <slot />
  </DialogFrame>
</template>
