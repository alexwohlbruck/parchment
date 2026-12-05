<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { cn } from '@/lib/utils'

const props = withDefaults(
  defineProps<{
    count: number | string
    /** `overlay` pins a filled dot to the corner of a relatively positioned parent. */
    variant?: 'inline' | 'overlay'
    class?: HTMLAttributes['class']
  }>(),
  { variant: 'inline' },
)

const VARIANT_CLASS = {
  inline: 'text-[10px] font-bold text-muted-foreground bg-foreground/5 rounded-full px-1.5 py-0.5 leading-none',
  overlay:
    'absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-primary px-1 text-[10px] font-semibold leading-none tabular-nums text-primary-foreground ring-2 ring-background',
}
</script>

<template>
  <span :class="cn(VARIANT_CLASS[props.variant], props.class)">{{ count }}</span>
</template>
