<script setup lang="ts">
import { AvatarRoot } from 'reka-ui'
import { avatarVariants } from '.'
import { cn } from '@/lib/utils'

interface Props {
  size?: NonNullable<Parameters<typeof avatarVariants>[0]>['size']
  class?: string
}

const props = withDefaults(defineProps<Props>(), {
  size: 'sm',
})
</script>

<template>
  <AvatarRoot :class="cn(avatarVariants({ size }), props.class)">
    <slot />
  </AvatarRoot>
</template>
