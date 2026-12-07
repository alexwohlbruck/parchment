<script setup lang="ts">
import { computed, ref } from 'vue'
import ResponsivePopover from '@/components/responsive/ResponsivePopover.vue'
import { TimePicker } from '@/components/ui/time-picker'
import { formatClockTime } from '@/lib/time-format'

/**
 * A time of day shown as a chip, dialled through the app's own picker.
 * `<input type="time">` renders as a different, oversized control on every
 * platform, which is what made the hours editor so tall.
 */
const props = defineProps<{
  modelValue: string
  /** A closing time: midnight is written as OSM's 24:00 rather than 00:00. */
  closing?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const open = ref(false)

const dialled = computed(() =>
  props.modelValue === '24:00' ? '00:00' : props.modelValue,
)

function pick(time: string) {
  emit('update:modelValue', props.closing && time === '00:00' ? '24:00' : time)
}

const label = computed(() => formatClockTime(dialled.value))
</script>

<template>
  <ResponsivePopover v-model:open="open" fit-content desktop-content-class="w-auto p-1">
    <template #trigger>
      <button
        type="button"
        class="min-w-[4.75rem] rounded-md border border-input px-2 py-1 text-center text-xs tabular-nums transition-colors hover:bg-accent"
      >
        {{ label }}
      </button>
    </template>
    <template #content>
      <TimePicker
        class="w-56 border-0"
        :model-value="dialled"
        @update:model-value="pick"
      />
    </template>
  </ResponsivePopover>
</template>
