<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { ArrowLeftIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'

withDefaults(
  defineProps<{
    title?: string
    showBack?: boolean
    size?: 'sm' | 'lg'
  }>(),
  { showBack: true, size: 'sm' },
)

const emit = defineEmits<{ back: [] }>()

const { t } = useI18n()
</script>

<template>
  <div class="flex items-center" :class="size === 'sm' ? 'gap-2' : 'gap-3'">
    <Button
      v-if="showBack"
      variant="ghost"
      :size="size === 'sm' ? 'icon-sm' : 'icon'"
      :label="t('general.back')"
      :class="size === 'sm' ? 'rounded-full shrink-0' : 'shrink-0 -ml-2'"
      @click="emit('back')"
    >
      <ArrowLeftIcon :class="size === 'sm' ? 'size-4' : 'size-5'" />
    </Button>
    <div class="flex-1 min-w-0">
      <h2
        v-if="title"
        class="font-semibold truncate"
        :class="size === 'sm' ? 'text-base' : 'text-lg'"
      >
        {{ title }}
      </h2>
      <slot name="title" />
    </div>
    <slot name="actions" />
  </div>
</template>
