<script setup lang="ts">
import { Button } from '@/components/ui/button'
import MapControlFade from './MapControlFade.vue'

defineOptions({ inheritAttrs: false })

withDefaults(defineProps<{ label: string; visible?: boolean }>(), {
  visible: true,
})
</script>

<template>
  <MapControlFade>
    <Button v-if="visible" variant="outline" v-bind="$attrs" :label="label">
      <slot />
    </Button>
  </MapControlFade>
</template>
