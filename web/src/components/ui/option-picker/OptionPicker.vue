<script setup lang="ts">
import { computed } from 'vue'
import { CheckIcon, ChevronDownIcon, PlusIcon, TrashIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'

export interface PickerOption {
  value: string
  label: string
  detail?: string
  group?: string
  removable?: boolean
}

const props = defineProps<{
  options: PickerOption[]
  modelValue?: string
  placeholder?: string
  addLabel: string
  disabled?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
  add: []
  remove: [value: string]
}>()

const current = computed(() => props.options.find(option => option.value === props.modelValue))
</script>

<template>
  <DropdownMenu>
    <DropdownMenuTrigger as-child :disabled="disabled">
      <Button variant="outline" class="w-full justify-between font-normal">
        <span class="truncate" :class="{ 'text-muted-foreground': !current }">
          {{ current?.label ?? placeholder }}
        </span>
        <ChevronDownIcon class="size-4 shrink-0 opacity-50" />
      </Button>
    </DropdownMenuTrigger>
    <DropdownMenuContent align="start" class="w-[var(--reka-dropdown-menu-trigger-width)]">
      <DropdownMenuItem
        v-for="option in options"
        :key="option.value"
        class="group relative pl-8 pr-2"
        @click="emit('update:modelValue', option.value)"
      >
        <CheckIcon v-if="option.value === modelValue" class="absolute left-2 size-4" />
        <span class="flex-1 truncate">{{ option.label }}</span>
        <Button
          v-if="option.removable"
          variant="ghost"
          size="sm"
          class="ml-2 size-6 p-0 opacity-0 group-hover:opacity-100"
          @click.stop="emit('remove', option.value)"
        >
          <TrashIcon class="size-3" />
        </Button>
      </DropdownMenuItem>
      <DropdownMenuSeparator />
      <DropdownMenuItem class="gap-2" @click="emit('add')">
        <PlusIcon class="size-4" />
        <span>{{ addLabel }}</span>
      </DropdownMenuItem>
    </DropdownMenuContent>
  </DropdownMenu>
</template>
