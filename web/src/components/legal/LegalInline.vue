<script setup lang="ts">
import type { Inline } from '@/lib/legal/legal-markdown'

defineProps<{ content: Inline[] }>()
</script>

<template>
  <template v-for="(part, index) in content" :key="index">
    <strong v-if="part.type === 'strong'" class="font-semibold">{{ part.text }}</strong>
    <code v-else-if="part.type === 'code'" class="rounded bg-muted px-1 text-[0.9em]">{{ part.text }}</code>
    <a
      v-else-if="part.type === 'link'"
      :href="part.href"
      class="text-primary underline-offset-2 hover:underline"
      :target="part.href.startsWith('http') ? '_blank' : undefined"
      :rel="part.href.startsWith('http') ? 'noopener noreferrer' : undefined"
    >{{ part.text }}</a>
    <template v-else>{{ part.text }}</template>
  </template>
</template>
