<script setup lang="ts">
import { ref } from 'vue'
import AutoFormLabel from './AutoFormLabel.vue'
import { beautifyObjectName } from './utils'
import type { FieldProps } from './interface'
import { FormControl, FormDescription, FormField, FormItem, FormMessage } from '@/components/ui/form'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Input } from '@/components/ui/input'

const props = defineProps<FieldProps>()

const CUSTOM = '__custom__'
const custom = ref(false)

const suggested = (value: unknown) => props.config?.suggestions?.some(s => s.value === value)

function selected(value: unknown): string | undefined {
  if (custom.value || (value && !suggested(value))) return CUSTOM
  return typeof value === 'string' && value ? value : undefined
}

function choose(value: unknown, change: (value: unknown) => void) {
  custom.value = value === CUSTOM
  change(custom.value ? '' : value)
}
</script>

<template>
  <FormField v-slot="slotProps" :name="fieldName">
    <FormItem>
      <AutoFormLabel v-if="!config?.hideLabel" :required="required">
        {{ config?.label || beautifyObjectName(label ?? fieldName) }}
      </AutoFormLabel>
      <FormControl>
        <div class="flex flex-col gap-2">
          <Select
            :disabled="disabled"
            :model-value="selected(slotProps.value)"
            @update:model-value="choose($event, slotProps.handleChange)"
          >
            <SelectTrigger class="w-full">
              <SelectValue :placeholder="config?.inputProps?.placeholder" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem v-for="suggestion in config?.suggestions" :key="suggestion.value" :value="suggestion.value">
                {{ suggestion.label }}
              </SelectItem>
              <div class="-mx-1 my-1 h-px bg-border" />
              <SelectItem :value="CUSTOM">
                {{ $t('general.custom') }}
              </SelectItem>
            </SelectContent>
          </Select>
          <Input
            v-if="selected(slotProps.value) === CUSTOM"
            v-bind="slotProps.componentField"
            :disabled="disabled"
            :placeholder="config?.customPlaceholder"
            autofocus
          />
        </div>
      </FormControl>
      <FormDescription v-if="config?.description">
        {{ config.description }}
      </FormDescription>
      <FormMessage />
    </FormItem>
  </FormField>
</template>
