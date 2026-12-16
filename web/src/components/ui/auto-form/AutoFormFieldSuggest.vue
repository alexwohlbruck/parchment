<script setup lang="ts">
import { onMounted, ref, shallowRef } from 'vue'
import AutoFormLabel from './AutoFormLabel.vue'
import { beautifyObjectName } from './utils'
import type { FieldProps } from './interface'
import { FormControl, FormDescription, FormField, FormItem, FormMessage } from '@/components/ui/form'
import { SearchPicker, type PickerOption } from '@/components/ui/option-picker'

const props = defineProps<FieldProps>()

const options = shallowRef<PickerOption[]>([])
const loading = ref(false)

onMounted(async () => {
  const load = props.config?.picker?.load
  if (!load) return
  loading.value = true
  try {
    options.value = await load()
  } catch {
    options.value = []
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <FormField v-slot="{ value, handleChange }" :name="fieldName">
    <FormItem>
      <AutoFormLabel v-if="!config?.hideLabel" :required="required">
        {{ config?.label || beautifyObjectName(label ?? fieldName) }}
      </AutoFormLabel>
      <FormControl>
        <SearchPicker
          v-if="config?.picker"
          :pinned="config.picker.pinned"
          :options="options"
          :loading="loading"
          :model-value="value || config.picker.pinned[0]?.value"
          :placeholder="config.inputProps?.placeholder"
          :search-placeholder="config.picker.searchPlaceholder"
          :pinned-heading="config.picker.pinnedHeading"
          :ungrouped-heading="config.picker.ungroupedHeading"
          :custom-label="config.picker.customLabel"
          :disabled="disabled"
          @update:model-value="handleChange"
        >
          <template #empty>{{ config.picker.emptyLabel }}</template>
        </SearchPicker>
      </FormControl>
      <FormDescription v-if="config?.description">
        {{ config.description }}
      </FormDescription>
      <FormMessage />
    </FormItem>
  </FormField>
</template>
