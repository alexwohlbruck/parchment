<script setup lang="ts">
import { markRaw } from 'vue'
import { ChevronRight } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import type { MenuItem, MenuItemDefinition, MenuSubmenu } from './menu.types'

defineProps<{ item: MenuItemDefinition }>()

const emit = defineEmits<{
  select: [item: MenuItem]
  openSubmenu: [submenu: MenuSubmenu]
}>()

const ACTIVE_CLASS =
  'bg-primary-100 text-primary-800 dark:bg-primary-800 dark:text-primary-200'
</script>

<template>
  <Separator v-if="item.type === 'separator'" class="my-2" />

  <template v-else-if="item.type === 'label'">
    <component
      v-if="item.customComponent"
      :is="markRaw(item.customComponent)"
      v-bind="item.customProps"
    />
    <div v-else class="px-2 py-1.5 text-xs font-semibold">
      {{ item.label }}
    </div>
  </template>

  <component
    v-else-if="item.type === 'custom'"
    :is="markRaw(item.component)"
    v-bind="item.props"
  />

  <Button
    v-else-if="item.type === 'item'"
    variant="ghost"
    class="w-full h-auto min-h-11 px-3 py-2 gap-2"
    :class="[
      item.trailing ? 'justify-between' : 'justify-start',
      {
        'text-destructive hover:text-destructive':
          item.variant === 'destructive' && !item.disabled,
        'opacity-50 cursor-not-allowed': item.disabled,
        [ACTIVE_CLASS]: item.active && !item.disabled,
      },
    ]"
    :disabled="item.disabled"
    @click="emit('select', item)"
  >
    <span class="flex items-center gap-2 min-w-0 flex-1">
      <component
        v-if="item.icon"
        :is="item.icon"
        :class="[
          'size-4 shrink-0',
          {
            'text-destructive':
              item.variant === 'destructive' && !item.disabled,
          },
        ]"
      />
      <span class="min-w-0 break-words">{{ item.label }}</span>
    </span>
    <component
      v-if="item.trailing"
      :is="item.trailing"
      v-bind="item.trailingProps"
      @click.stop
    />
  </Button>

  <Button
    v-else-if="item.type === 'submenu'"
    variant="ghost"
    class="w-full justify-between h-auto min-h-11 px-3 py-2"
    :class="{
      'opacity-50 cursor-not-allowed': item.disabled,
      [ACTIVE_CLASS]: item.active && !item.disabled,
    }"
    :disabled="item.disabled"
    @click="emit('openSubmenu', item)"
  >
    <span class="flex items-center gap-2">
      <component v-if="item.icon" :is="item.icon" class="size-4 shrink-0" />
      <span>{{ item.label }}</span>
    </span>
    <ChevronRight class="size-4 shrink-0 text-muted-foreground" />
  </Button>
</template>
