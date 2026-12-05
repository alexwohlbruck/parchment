<script setup lang="ts">
import { PencilIcon } from 'lucide-vue-next'
import BrandLogo from './BrandLogo.vue'
import PresetIcon from './PresetIcon.vue'
import type { PresetSummary } from '@/types/quick-edit.types'

defineProps<{
  title: string
  preset?: Pick<PresetSummary, 'iconName' | 'iconPack' | 'iconCategory'> | null
  /** Takes the preset icon's place when the feature belongs to a known brand. */
  brand?: { logo: string | null; name: string } | null
}>()
</script>

<template>
  <div class="mb-4 flex items-start gap-2">
    <div class="flex min-w-0 items-center gap-2">
      <BrandLogo v-if="brand" :src="brand.logo" :name="brand.name" size="sm" />
      <PresetIcon v-else-if="preset" :preset="preset" size="sm" />
      <div
        v-else
        class="flex size-8 shrink-0 items-center justify-center rounded-full bg-emerald-600"
      >
        <PencilIcon class="size-4 text-white" />
      </div>
      <div class="min-w-0">
        <h2 class="truncate text-lg font-semibold leading-tight">
          {{ title }}
        </h2>
        <slot />
      </div>
    </div>
  </div>
</template>
