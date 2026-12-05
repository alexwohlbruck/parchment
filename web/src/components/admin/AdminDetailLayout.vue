<script setup lang="ts">
import { useRouter, type RouteLocationRaw } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { EmptyState } from '@/components/ui/empty-state'
import { ChevronLeftIcon } from 'lucide-vue-next'

defineProps<{
  loading: boolean
  found: boolean
  notFoundTitle: string
  back: RouteLocationRaw
}>()

const { t } = useI18n()
const router = useRouter()
</script>

<template>
  <div v-if="loading" class="flex items-center justify-center py-12">
    <Spinner class="text-muted-foreground" />
  </div>

  <EmptyState v-else-if="!found" :title="notFoundTitle" />

  <div v-else class="flex flex-col gap-6">
    <div class="flex items-start gap-4">
      <Button
        variant="ghost"
        size="icon"
        class="mt-1 shrink-0"
        :label="t('general.back')"
        @click="router.push(back)"
      >
        <ChevronLeftIcon class="size-5" />
      </Button>
      <div class="flex-1 min-w-0">
        <slot name="header" />
      </div>
      <div v-if="$slots.actions" class="flex gap-2 shrink-0">
        <slot name="actions" />
      </div>
    </div>

    <div class="flex flex-col gap-6 ml-12">
      <slot />
    </div>
  </div>
</template>
