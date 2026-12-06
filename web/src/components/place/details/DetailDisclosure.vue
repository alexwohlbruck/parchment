<script setup lang="ts">
import type { Component } from 'vue'
import { ChevronDownIcon } from 'lucide-vue-next'
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from '@/components/ui/collapsible'

withDefaults(
  defineProps<{
    icon: Component
    title?: string
    subtitle?: string | null
    align?: 'start' | 'center'
  }>(),
  { align: 'center' },
)

const open = defineModel<boolean>('open', { default: false })
</script>

<template>
  <Collapsible v-model:open="open">
    <div class="group flex items-center min-w-0">
      <CollapsibleTrigger
        class="flex flex-1 gap-3 min-w-0 text-left cursor-pointer"
        :class="align === 'start' ? 'items-start' : 'items-center'"
      >
        <component
          :is="icon"
          class="size-4 shrink-0 text-muted-foreground"
          :class="{ 'mt-0.5': align === 'start' }"
        />
        <span class="flex flex-col flex-1 min-w-0">
          <span class="text-sm font-medium">
            <slot name="title">{{ title }}</slot>
          </span>
          <span v-if="subtitle" class="text-xs text-muted-foreground truncate mt-0.5">
            {{ subtitle }}
          </span>
        </span>
      </CollapsibleTrigger>
      <slot name="actions" />
      <CollapsibleTrigger
        tabindex="-1"
        aria-hidden="true"
        class="ml-2 grid size-6 shrink-0 place-items-center rounded-md hover:bg-accent cursor-pointer"
      >
        <ChevronDownIcon
          class="h-4 w-4 text-muted-foreground transition-transform group-hover:text-foreground"
          :class="{ 'rotate-180': open }"
        />
      </CollapsibleTrigger>
    </div>

    <CollapsibleContent>
      <div class="mt-3 bg-muted/30 rounded-md p-3">
        <slot />
      </div>
    </CollapsibleContent>
  </Collapsible>
</template>
