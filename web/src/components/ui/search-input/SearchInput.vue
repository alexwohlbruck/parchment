<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { SearchIcon, XIcon } from 'lucide-vue-next'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'

defineOptions({ inheritAttrs: false })

const props = defineProps<{
  placeholder?: string
  /** Shows a clear button while there is text. */
  clearable?: boolean
  /** Sizes and places the field; attributes other than `class` go to the input. */
  class?: HTMLAttributes['class']
  inputClass?: HTMLAttributes['class']
}>()

const model = defineModel<string>({ default: '' })
</script>

<template>
  <div :class="cn('relative', props.class)">
    <SearchIcon
      class="pointer-events-none absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground"
    />
    <Input
      v-model="model"
      :placeholder="placeholder ?? $t('general.search')"
      :class="cn('w-full pl-8', clearable && model && 'pr-8', inputClass)"
      v-bind="$attrs"
    />
    <button
      v-if="clearable && model"
      type="button"
      class="absolute right-2 top-1/2 flex size-5 -translate-y-1/2 items-center justify-center rounded-sm text-muted-foreground hover:text-foreground"
      :aria-label="$t('general.clearSearch')"
      @click="model = ''"
    >
      <XIcon class="size-3.5" />
    </button>
  </div>
</template>
