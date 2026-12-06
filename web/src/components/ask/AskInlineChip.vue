<script setup lang="ts">
import { Primitive, type PrimitiveProps } from 'reka-ui'

withDefaults(defineProps<PrimitiveProps>(), { as: 'span' })
</script>

<template>
  <Primitive
    :as="as"
    :as-child="asChild"
    class="rounded-md border border-border/60 bg-muted/60 px-1.5"
  >
    <slot />
  </Primitive>
</template>
