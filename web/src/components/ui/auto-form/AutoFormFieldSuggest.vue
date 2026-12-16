<script setup lang="ts">
import AutoFormLabel from './AutoFormLabel.vue'
import { beautifyObjectName } from './utils'
import type { FieldProps } from './interface'
import { FormControl, FormDescription, FormField, FormItem, FormMessage } from '@/components/ui/form'
import { OptionPicker, type PickerOption } from '@/components/ui/option-picker'
import { useAppService } from '@/services/app.service'

const props = defineProps<FieldProps>()
const appService = useAppService()

function options(value: unknown): PickerOption[] {
  const suggestions = props.config?.suggestions ?? []
  if (typeof value !== 'string' || !value || suggestions.some(s => s.value === value)) return suggestions
  return [...suggestions, { value, label: value, removable: true }]
}

async function addCustom(change: (value: string) => void) {
  const value = await appService.prompt({
    title: props.config?.addLabel,
    inputProps: { placeholder: props.config?.customPlaceholder },
  })
  if (value?.trim()) change(value.trim())
}
</script>

<template>
  <FormField v-slot="{ value, handleChange }" :name="fieldName">
    <FormItem>
      <AutoFormLabel v-if="!config?.hideLabel" :required="required">
        {{ config?.label || beautifyObjectName(label ?? fieldName) }}
      </AutoFormLabel>
      <FormControl>
        <OptionPicker
          :options="options(value)"
          :model-value="value || config?.suggestions?.[0]?.value"
          :placeholder="config?.inputProps?.placeholder"
          :add-label="config?.addLabel ?? $t('general.custom')"
          :disabled="disabled"
          @update:model-value="handleChange"
          @add="addCustom(handleChange)"
          @remove="handleChange('')"
        />
      </FormControl>
      <FormDescription v-if="config?.description">
        {{ config.description }}
      </FormDescription>
      <FormMessage />
    </FormItem>
  </FormField>
</template>
