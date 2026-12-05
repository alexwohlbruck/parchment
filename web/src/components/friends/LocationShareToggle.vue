<script setup lang="ts">
import { Switch } from '@/components/ui/switch'
import type { ShareDuration } from '@/lib/friends/share-duration'
import ShareDurationMenu from './ShareDurationMenu.vue'

defineProps<{
  sharing: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{
  share: [duration: ShareDuration]
  stop: []
}>()
</script>

<template>
  <Switch
    v-if="sharing"
    :model-value="true"
    :disabled="disabled"
    @update:model-value="emit('stop')"
  />
  <ShareDurationMenu v-else :disabled="disabled" @select="emit('share', $event)">
    <Switch
      :model-value="false"
      :disabled="disabled"
      class="data-[state=open]:bg-input"
    />
  </ShareDurationMenu>
</template>
