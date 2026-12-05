<script setup lang="ts">
import Caption from '@/components/ui/typography/Caption.vue'
import Badge from '@/components/ui/badge/Badge.vue'
import type { BadgeVariants } from '@/components/ui/badge'
import Kbd from '@/components/ui/kbd/Kbd.vue'
import { provideControlLabel } from '@/components/ui/label'
import SyncScopeToggle from './SyncScopeToggle.vue'
import type { CommandName } from '@/lib/command/command-name'
import type { Component } from 'vue'

interface Props {
  title: string
  description?: string
  block?: boolean
  icon?: Component
  badge?: string
  badgeVariant?: BadgeVariants['variant']
  commandId?: CommandName
  /** Preference path this item edits, when it can follow the account. */
  syncKey?: string
}

defineProps<Props>()

const controlId = provideControlLabel()
</script>

<template>
  <div class="flex justify-between gap-2 items-center">
    <div class="flex items-center gap-3 min-w-0">
      <component v-if="icon" :is="icon" class="size-5 shrink-0" />
      <div class="min-w-0" :class="{ 'self-start mt-2.5': block }">
        <div class="flex items-center gap-2">
          <label :for="controlId" class="scroll-m-20 text-sm">{{ title }}</label>
          <Badge
            v-if="badge"
            :variant="badgeVariant || 'secondary'"
            class="text-[10px] px-1.5 py-0"
          >
            {{ badge }}
          </Badge>
          <Kbd v-if="commandId" :command-id="commandId" size="xs" />
          <SyncScopeToggle v-if="syncKey" :sync-key="syncKey" />
        </div>
        <Caption v-if="description" class="[overflow-wrap:anywhere]">
          {{ description }}
        </Caption>
      </div>
    </div>
    <slot></slot>
  </div>
</template>
