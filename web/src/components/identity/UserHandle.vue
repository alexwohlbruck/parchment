<script setup lang="ts">
import { Code } from '@/components/ui/code'
import CopyButton from '@/components/ui/copy-button/CopyButton.vue'
import { AtSign } from 'lucide-vue-next'

defineProps<{
  handle: string
  copyMessage?: string
}>()
</script>

<template>
  <div class="flex gap-2 items-stretch">
    <Code class="flex-1 px-3 py-2 text-sm font-mono flex items-center gap-2">
      <AtSign class="h-4 w-4 text-muted-foreground shrink-0" />
      {{ handle }}
    </Code>
    <CopyButton :text="handle" :message="copyMessage" variant="outline" />
  </div>
</template>
