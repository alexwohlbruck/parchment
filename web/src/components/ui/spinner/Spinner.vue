<script setup lang="ts">
import { Loader2Icon } from 'lucide-vue-next'
import type { VariantProps } from 'class-variance-authority'
import { spinnerVariants } from '.'
import { cn } from '@/lib/utils'

withDefaults(
  defineProps<{ size?: VariantProps<typeof spinnerVariants>['size'] }>(),
  { size: 'default' },
)
</script>

<template>
  <!-- Colour comes from the caller's own class. -->
  <Loader2Icon :class="cn(spinnerVariants({ size }), $attrs.class ?? '')" />
</template>
