<script setup lang="ts">
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import { Card } from '@/components/ui/card'
import { Checkbox } from '@/components/ui/checkbox'
import Badge from '@/components/ui/badge/Badge.vue'

export interface AdminChecklistItem {
  id: string
  title: string
  detail?: string | null
  checked: boolean
  /** Never editable here, as opposed to briefly disabled while saving. */
  locked: boolean
  badge?: string
  /** Makes the title a link instead of part of the checkbox label. */
  to?: RouteLocationRaw
}

defineProps<{
  items: AdminChecklistItem[]
  disabled?: boolean
}>()

const emit = defineEmits<{ toggle: [id: string, checked: boolean] }>()
</script>

<template>
  <Card class="p-0 overflow-hidden">
    <ul class="divide-y divide-border">
      <li
        v-for="item in items"
        :key="item.id"
        class="flex items-center gap-3 px-4 py-3 text-sm"
        :class="{ 'hover:bg-muted/50': !item.locked }"
      >
        <label
          class="flex items-center gap-3"
          :class="[
            item.locked ? 'cursor-default' : 'cursor-pointer',
            { 'flex-1 min-w-0': !item.to },
          ]"
        >
          <Checkbox
            :model-value="item.checked"
            :disabled="item.locked || disabled"
            @update:model-value="checked => emit('toggle', item.id, checked === true)"
          />
          <span v-if="item.to" class="sr-only">{{ item.title }}</span>
          <span v-else class="flex-1 min-w-0">
            <span class="font-medium">{{ item.title }}</span>
            <span v-if="item.detail" class="text-muted-foreground ml-2">{{ item.detail }}</span>
          </span>
        </label>
        <RouterLink v-if="item.to" :to="item.to" class="flex-1 min-w-0">
          <span class="font-medium hover:underline">{{ item.title }}</span>
          <span v-if="item.detail" class="text-muted-foreground ml-2">{{ item.detail }}</span>
        </RouterLink>
        <Badge v-if="item.badge" variant="secondary">{{ item.badge }}</Badge>
      </li>
    </ul>
  </Card>
</template>
