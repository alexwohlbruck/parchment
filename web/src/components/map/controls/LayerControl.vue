<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import MapControlButton from './MapControlButton.vue'
import { Layers3Icon } from 'lucide-vue-next'
import LayerSelector from '@/components/map/layers/LayerSelector.vue'
import ResponsiveHoverCard from '@/components/responsive/ResponsiveHoverCard.vue'

const { t } = useI18n()
</script>

<template>
  <ResponsiveHoverCard
    :open-delay="0"
    :close-delay="100"
    side="left"
    align="end"
    :side-offset="12"
    desktop-content-class="w-[380px] max-w-[calc(100vw-3.75rem)] max-h-[calc(var(--reka-hover-card-content-available-height)-1rem)] overflow-y-auto rounded-md p-0 shadow-xl"
    mobile-content-class="p-0"
    :custom-snap-points="['400px', 1]"
    dynamic-peek
  >
    <template #trigger>
      <MapControlButton :label="t('layers.title')" size="icon-sm" class="rounded-md size-11">
        <Layers3Icon class="size-5" />
      </MapControlButton>
    </template>

    <template #content>
      <LayerSelector />
    </template>
  </ResponsiveHoverCard>
</template>
