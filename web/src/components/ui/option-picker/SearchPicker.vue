<script setup lang="ts">
import { computed, ref } from 'vue'
import { CheckIcon, ChevronDownIcon } from 'lucide-vue-next'
import { ComboboxTrigger } from 'reka-ui'
import { Button } from '@/components/ui/button'
import {
  Combobox,
  ComboboxAnchor,
  ComboboxEmpty,
  ComboboxGroup,
  ComboboxInput,
  ComboboxItem,
  ComboboxList,
} from '@/components/ui/combobox'
import { Spinner } from '@/components/ui/spinner'
import type { PickerOption } from './OptionPicker.vue'

const props = defineProps<{
  pinned: PickerOption[]
  options: PickerOption[]
  modelValue?: string
  placeholder?: string
  searchPlaceholder?: string
  pinnedHeading: string
  ungroupedHeading: string
  customLabel: (value: string) => string
  loading?: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const open = ref(false)
const query = ref('')

const byValue = computed(() => new Map(props.options.map(option => [option.value, option])))
const pinned = computed(() => props.pinned.map((option) => {
  const loaded = byValue.value.get(option.value)
  return { ...option, detail: [loaded?.group, loaded?.detail].filter(Boolean).join(' · ') }
}))
const pinnedValues = computed(() => new Set(props.pinned.map(option => option.value)))
const rest = computed(() => props.options.filter(option => !pinnedValues.value.has(option.value)))

const matches = (option: PickerOption) => {
  const q = query.value.trim().toLowerCase()
  return !q || [option.label, option.value, option.group].some(text => text?.toLowerCase().includes(q))
}

const current = computed(() =>
  pinned.value.find(option => option.value === props.modelValue)
  ?? byValue.value.get(props.modelValue ?? '')
  ?? (props.modelValue ? { value: props.modelValue, label: props.modelValue } : undefined),
)
const shownPinned = computed(() => {
  const list = current.value && !pinnedValues.value.has(current.value.value) ? [...pinned.value, current.value] : pinned.value
  return list.filter(matches)
})
const shownGroups = computed(() => {
  const groups = new Map<string, PickerOption[]>()
  for (const option of rest.value) {
    if (option.value === props.modelValue || !matches(option)) continue
    const heading = option.group ?? props.ungroupedHeading
    groups.set(heading, [...(groups.get(heading) ?? []), option])
  }
  return [...groups].sort(([a], [b]) =>
    a === props.ungroupedHeading ? 1 : b === props.ungroupedHeading ? -1 : a.localeCompare(b, undefined, { sensitivity: 'base' }),
  )
})
const custom = computed(() => {
  const q = query.value.trim()
  return q.includes('/') && !q.includes(' ') && q !== props.modelValue && !byValue.value.has(q) ? q : ''
})

function select(value: unknown) {
  if (typeof value !== 'string' || !value) return
  emit('update:modelValue', value)
  open.value = false
}
</script>

<template>
  <Combobox
    v-model:open="open"
    :model-value="modelValue"
    ignore-filter
    reset-search-term-on-select
    :disabled="disabled"
    @update:model-value="select"
  >
    <ComboboxAnchor as-child>
      <ComboboxTrigger as-child>
        <Button variant="outline" class="w-full justify-between font-normal">
          <span class="truncate" :class="{ 'text-muted-foreground': !current }">
            {{ current?.label ?? placeholder }}
          </span>
          <ChevronDownIcon class="size-4 shrink-0 opacity-50" />
        </Button>
      </ComboboxTrigger>
    </ComboboxAnchor>
    <ComboboxList align="start" class="p-0">
      <ComboboxInput
        v-model="query"
        :placeholder="searchPlaceholder"
        :display-value="() => ''"
        wrapper-class="h-9 rounded-none border-0 border-b shadow-none focus-within:ring-0"
        auto-focus
      />
      <div class="max-h-72 overflow-y-auto">
        <ComboboxEmpty v-if="!loading && !custom" class="py-4 text-muted-foreground">
          <slot name="empty" />
        </ComboboxEmpty>
        <ComboboxGroup v-if="shownPinned.length" :heading="pinnedHeading">
          <ComboboxItem
            v-for="option in shownPinned"
            :key="option.value"
            :value="option.value"
            class="pl-8"
          >
            <CheckIcon v-if="option.value === modelValue" class="absolute left-2" />
            <span class="flex-1 truncate">{{ option.label }}</span>
            <span v-if="option.detail" class="shrink-0 text-xs text-muted-foreground">{{ option.detail }}</span>
          </ComboboxItem>
        </ComboboxGroup>
        <ComboboxGroup v-if="custom">
          <ComboboxItem :value="custom" class="pl-8 text-muted-foreground">
            {{ customLabel(custom) }}
          </ComboboxItem>
        </ComboboxGroup>
        <div v-if="loading" class="flex justify-center py-3">
          <Spinner class="size-4" />
        </div>
        <ComboboxGroup v-for="[heading, group] in shownGroups" :key="heading" :heading="heading">
          <ComboboxItem
            v-for="option in group"
            :key="option.value"
            :value="option.value"
            class="pl-8"
          >
            <span class="flex-1 truncate">{{ option.label }}</span>
            <span v-if="option.detail" class="shrink-0 text-xs text-muted-foreground">{{ option.detail }}</span>
          </ComboboxItem>
        </ComboboxGroup>
      </div>
    </ComboboxList>
  </Combobox>
</template>
