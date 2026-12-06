<script setup lang="ts">
defineProps<{ label: string }>()
</script>

<template>
  <div class="flex items-center justify-between gap-3 py-1.5 min-h-8">
    <span class="text-xs shrink-0">{{ label }}</span>
    <div class="flex min-w-0 items-center justify-end gap-2">
      <slot />
    </div>
  </div>
</template>
