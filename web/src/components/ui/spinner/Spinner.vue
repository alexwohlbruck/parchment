<script setup lang="ts">
import { Loader2Icon } from 'lucide-vue-next'
import { spinnerVariants } from '.'
import { VariantProps } from 'class-variance-authority'
import { PrimitiveProps } from 'reka-ui'
import { cn } from '@/lib/utils'

interface SpinnerVariantProps extends VariantProps<typeof spinnerVariants> {}

interface Props extends PrimitiveProps {
  size?: SpinnerVariantProps['size']
}

withDefaults(defineProps<Props>(), {
  size: 'default',
})
</script>

<template>
  <!-- Colour comes from the caller's own class. -->
  <Loader2Icon :class="cn(spinnerVariants({ size }), $attrs.class ?? '')" />
</template>
