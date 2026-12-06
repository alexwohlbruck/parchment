<script setup lang="ts">
import { computed, useSlots, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Toggle } from '@/components/ui/toggle'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
} from '@/components/ui/select'
import { cn } from '@/lib/utils'

export interface ChipOption {
  label: string
  value: string | number | boolean
  disabled?: boolean
  icon?: Component
}

const CLEAR_VALUE = '__clear__'

const {
  dropdownValue,
  label,
  as = 'button',
  variant = 'button',
  size = 'xs',
  disabled = false,
  options,
  icon,
  modelValue,
  showClear = true,
  class: className,
} = defineProps<{
  icon?: Component
  label: string
  /** Root element of a `button` chip; `a` with an `href` makes it a link. */
  as?: string
  variant?: 'button' | 'toggle' | 'dropdown'
  size?: 'xs' | 'sm' | 'default' | 'lg'
  disabled?: boolean
  modelValue?: boolean
  dropdownValue?: string | number | boolean
  options?: ChipOption[]
  showClear?: boolean
  class?: string
}>()

const emit = defineEmits<{
  click: []
  'update:modelValue': [value: boolean]
  'update:dropdownValue': [value: string]
}>()

const { t } = useI18n()
const slots = useSlots()

const chipClasses = computed(() => {
  return cn(
    'rounded-full gap-1 bg-background pl-2.5',
    slots.leading && 'h-auto gap-1.5 py-0.5 pl-0.5 pr-2.5 text-xs',
    className,
  )
})

const selectedOption = computed(() => {
  if (variant !== 'dropdown' || !options) return null
  return options.find(option => String(option.value) === String(dropdownValue))
})

const displayLabel = computed(() => selectedOption.value?.label ?? label)
const displayIcon = computed(() => selectedOption.value?.icon ?? icon)

function handleClick() {
  if (variant === 'button') {
    emit('click')
  } else if (variant === 'toggle') {
    emit('update:modelValue', !modelValue)
  }
}

function handleDropdownSelect(value: string) {
  emit('update:dropdownValue', value === CLEAR_VALUE ? '' : value)
}
</script>

<template>
  <Button
    v-if="variant === 'button'"
    :as="as"
    variant="outline"
    :size="size"
    :class="cn(chipClasses, 'whitespace-nowrap')"
    :disabled="disabled"
    @click="handleClick"
  >
    <slot name="leading" />
    <component v-if="displayIcon" :is="displayIcon" class="size-3.5" />
    <span class="whitespace-nowrap">{{ displayLabel }}</span>
  </Button>

  <Toggle
    v-else-if="variant === 'toggle'"
    variant="outline"
    :size="size"
    :class="cn(chipClasses, 'group whitespace-nowrap data-[state=on]:bg-primary data-[state=on]:text-primary-foreground data-[state=on]:border-primary data-[state=on]:hover:bg-primary/90 data-[state=on]:hover:text-primary-foreground data-[state=on]:shadow-xs')"
    :disabled="disabled"
    :model-value="modelValue ?? false"
    @click="handleClick"
  >
    <slot name="leading" />
    <component v-if="displayIcon" :is="displayIcon" class="size-3.5" />
    <span class="whitespace-nowrap">{{ displayLabel }}</span>
    <slot name="trailing" />
  </Toggle>

  <Select
    v-else
    :model-value="String(dropdownValue || '')"
    @update:model-value="(value) => handleDropdownSelect(String(value || ''))"
  >
    <SelectTrigger
      :class="cn(chipClasses, 'whitespace-nowrap h-8 w-auto')"
      :disabled="disabled"
    >
      <div class="flex items-center gap-1">
        <component v-if="displayIcon" :is="displayIcon" class="size-3.5" />
        <span class="whitespace-nowrap">{{ displayLabel }}</span>
      </div>
    </SelectTrigger>
    <SelectContent>
      <SelectItem
        v-if="showClear && dropdownValue && String(dropdownValue) !== ''"
        :key="CLEAR_VALUE"
        :value="CLEAR_VALUE"
      >
        <span class="text-muted-foreground italic">{{ t('general.clear') }}</span>
      </SelectItem>

      <SelectItem
        v-for="option in options"
        :key="String(option.value)"
        :value="String(option.value)"
        :disabled="option.disabled"
      >
        <div class="flex items-center gap-2">
          <component
            v-if="option.icon"
            :is="option.icon"
            class="size-4 text-muted-foreground"
          />
          <span>{{ option.label }}</span>
        </div>
      </SelectItem>
    </SelectContent>
  </Select>
</template>
