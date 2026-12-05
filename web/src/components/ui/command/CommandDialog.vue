<script setup lang="ts">
import { useEmitAsProps } from 'reka-ui'
import type { DialogRootEmits, DialogRootProps } from 'reka-ui'
import CommandRoot from './CommandRoot.vue'
import { Dialog, DialogContent } from '@/components/ui/dialog'
import { cn } from '@/lib/utils'

const props = defineProps<DialogRootProps & { class?: string }>()
const emits = defineEmits<DialogRootEmits>()

const emitsAsProps = useEmitAsProps(emits)
</script>

<template>
  <Dialog v-bind="{ ...props, ...emitsAsProps }">
    <DialogContent
      :class="cn('p-0 overflow-hidden shadow-lg', props.class)"
      :show-close-button="false"
    >
      <CommandRoot
        class="[&_[cmdk-group-heading]]:px-2 [&_[cmdk-group-heading]]:font-medium [&_[cmdk-group-heading]]:text-muted-foreground [&_[cmdk-group]:not([hidden])_~[cmdk-group]]:pt-0 [&_[cmdk-group]]:px-2 [&_[cmdk-input-wrapper]_svg]:h-5 [&_[cmdk-input-wrapper]_svg]:w-5 [&_[cmdk-input]]:h-12 [&_[cmdk-item]]:px-2 [&_[cmdk-item]]:py-3 [&_[cmdk-item]_svg]:h-5 [&_[cmdk-item]_svg]:w-5"
      >
        <slot />
      </CommandRoot>
    </DialogContent>
  </Dialog>
</template>
