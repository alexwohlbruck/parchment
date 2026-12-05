<script setup lang="ts">
import { computed, type Component } from 'vue'
import type { VariantProps } from 'class-variance-authority'
import { Primitive, type PrimitiveProps } from 'reka-ui'
import { buttonVariants } from '.'
import { cn } from '@/lib/utils'
import { Spinner } from '@/components/ui/spinner'

interface ButtonVariantProps extends VariantProps<typeof buttonVariants> {}

interface Props extends PrimitiveProps {
  variant?: ButtonVariantProps['variant']
  size?: ButtonVariantProps['size']
  icon?: Component
  /** Accessible name, for a button whose only content is an icon. */
  label?: string
  loading?: boolean
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  variant: 'default',
  size: 'default',
  as: 'button',
  disabled: false,
})

const inactive = computed(() => props.disabled || props.loading)
</script>

<template>
  <Primitive
    :as="as"
    :as-child="asChild"
    :class="
      cn(buttonVariants({ variant, size }), $attrs.class ?? '', {
        'opacity-50 pointer-events-none': disabled,
      })
    "
    :disabled="inactive"
    :aria-busy="loading || undefined"
  >
    <Spinner size="icon" v-if="loading" :class="{ 'mr-2': !size?.startsWith('icon') }" />

    <component
      v-if="icon && !loading"
      :is="icon"
      :class="{ 'mr-2': !size?.startsWith('icon'), 'size-4': true }"
    ></component>

    <span v-if="label" class="sr-only">{{ label }}</span>
    <slot />
  </Primitive>
</template>
