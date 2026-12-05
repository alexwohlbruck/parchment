<script setup lang="ts">
import { computed } from 'vue'
import { ExternalLink } from 'lucide-vue-next'
import { ItemRow } from '@/components/ui/item-row'
import UserAvatar from '@/components/identity/UserAvatar.vue'
import { handleAlias, handleDomain } from '@/lib/identity/handle'

const props = defineProps<{
  handle: string
  /** Marks a handle that lives on another server. */
  external?: boolean
}>()

const alias = computed(() => handleAlias(props.handle))
</script>

<template>
  <ItemRow :title="alias" size="lg" has-details>
    <template #icon>
      <UserAvatar :name="alias" class="shrink-0" />
    </template>
    <template #details="{ detailClass, iconClass }">
      <span class="flex items-center gap-1 text-muted-foreground truncate" :class="detailClass">
        @{{ handleDomain(handle) }}
        <ExternalLink v-if="external" :class="iconClass" />
      </span>
    </template>
    <template #trailing>
      <slot />
    </template>
  </ItemRow>
</template>
