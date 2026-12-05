<script setup lang="ts">
import { ref } from 'vue'
import DialogFrame from './DialogFrame.vue'
import type { ComponentDialogOptions } from '@/types/app.types'
import { cn } from '@/lib/utils'

interface Props extends ComponentDialogOptions {
  loading?: boolean
}

interface SubmittableComponent {
  submit?: () => unknown
}

const props = defineProps<Props>()
const emit = defineEmits<{
  submit: [payload: unknown]
}>()
const isValid = ref(true)
const componentRef = ref<SubmittableComponent | null>(null)
const frame = ref<InstanceType<typeof DialogFrame> | null>(null)

async function submit() {
  const result = await componentRef.value?.submit?.()
  if (result !== false) {
    // close before emitting so parent resolves and dialog disappears
    frame.value?.close()
    emit('submit', result ?? true)
  }
}

function keepOpenForListbox(e: Event) {
  const target = e.target as HTMLElement | null
  if (target?.closest('[data-slot=combobox-list], [data-slot=combobox-item], [role=listbox], [role=option]')) {
    e.preventDefault()
  }
}
</script>

<template>
  <DialogFrame
    ref="frame"
    :title="props.title"
    :description="props.description"
    :cancel-text="props.cancelText"
    :continue-text="props.continueText"
    :destructive="props.destructive"
    :loading="props.loading"
    :continue-disabled="!isValid"
    :content-class="cn('flex flex-col p-4 sm:p-6 h-full sm:h-auto w-full sm:max-h-[90vh] md:max-w-[70%] lg:max-w-[50vw] md:max-h-[90dvh] sm:max-h-[90dvh]', props.contentClass)"
    footer-class="flex flex-row gap-2"
    action-class="flex-1 sm:flex-none"
    @interact-outside="keepOpenForListbox"
    @continue="submit"
    @dismiss="emit('submit', false)"
  >
    <div class="overflow-y-auto h-full">
      <component
        ref="componentRef"
        :is="props.component"
        v-bind="props?.props || {}"
        :class="cn(props?.props?.class, 'overflow-y-auto')"
        @update:valid="(valid: boolean) => (isValid = valid)"
      />
    </div>

    <template #footer-start>
      <component :is="() => props.footerPrepend?.()" v-if="props.footerPrepend" />
      <div class="flex-1" />
    </template>
  </DialogFrame>
</template>
