<script setup lang="ts">
import { Avatar, AvatarFallback, AvatarImage, avatarVariants } from '@/components/ui/avatar'
import { nameInitials } from '@/lib/identity/display-name'

defineProps<{
  name: string
  picture?: string | null
  size?: NonNullable<Parameters<typeof avatarVariants>[0]>['size']
  class?: string
  fallbackClass?: string
}>()
</script>

<template>
  <Avatar :size="size" :class="$props.class">
    <AvatarImage v-if="picture" :src="picture" :alt="name" />
    <AvatarFallback :class="fallbackClass">{{ nameInitials(name) }}</AvatarFallback>
  </Avatar>
</template>
