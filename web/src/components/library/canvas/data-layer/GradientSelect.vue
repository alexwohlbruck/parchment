<script setup lang="ts">
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
} from '@/components/ui/select'

export interface GradientOption {
  id: string
  label: string
  gradient: string
}

const props = defineProps<{ modelValue: string; options: GradientOption[] }>()
const emit = defineEmits<{ 'update:modelValue': [id: string] }>()

const selected = () =>
  props.options.find(o => o.id === props.modelValue) ?? props.options[0]
</script>

<template>
  <Select
    :model-value="modelValue"
    @update:model-value="v => emit('update:modelValue', String(v))"
  >
    <SelectTrigger class="h-7 w-40 px-2 text-xs" :aria-label="selected()?.label">
      <span
        class="h-3 flex-1 rounded-sm"
        :style="{ background: selected()?.gradient }"
      />
    </SelectTrigger>
    <SelectContent>
      <SelectItem
        v-for="option in options"
        :key="option.id"
        :value="option.id"
        class="text-xs"
      >
        <span class="flex items-center gap-2">
          <span
            class="h-3 w-16 shrink-0 rounded-sm"
            :style="{ background: option.gradient }"
          />
          {{ option.label }}
        </span>
      </SelectItem>
    </SelectContent>
  </Select>
</template>
