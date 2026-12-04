<script setup lang="ts">
defineProps<{ label: string; color: string }>()
const emit = defineEmits<{ change: [color: string] }>()
</script>

<template>
  <label class="flex cursor-pointer items-center gap-3 rounded-lg px-1 py-1.5 hover:bg-muted/50">
    <span class="relative size-7 shrink-0 overflow-hidden rounded-md ring-1 ring-border ring-inset" :style="{ background: color }">
      <input
        type="color"
        :value="color"
        class="absolute inset-0 size-full cursor-pointer opacity-0"
        @input="emit('change', ($event.target as HTMLInputElement).value)"
      />
    </span>
    <span class="flex-1 text-sm">{{ label }}</span>
    <span class="font-mono text-xs text-muted-foreground">{{ color }}</span>
  </label>
</template>
