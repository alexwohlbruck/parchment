<script setup lang="ts">
import { computed } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import MapControlButton from './MapControlButton.vue'
import { Plus, Minus } from 'lucide-vue-next'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { ControlVisibility } from '@/types/map.types'

const { t } = useI18n()
const mapService = useMapService()
const mapStore = useMapStore()
const { controlSettings } = storeToRefs(mapStore)

const isVisible = computed(() => {
  return controlSettings.value.zoom === ControlVisibility.ALWAYS
})
</script>

<template>
  <div v-if="isVisible" class="flex flex-col rounded-md">
    <MapControlButton
      :label="t('map.controls.zoomIn')"
      size="icon-md"
      class="rounded-none rounded-t-md"
      @click="mapService.zoomIn()"
    >
      <Plus class="size-4" strokeWidth="2" />
    </MapControlButton>
    <MapControlButton
      :label="t('map.controls.zoomOut')"
      size="icon-md"
      class="rounded-none rounded-b-md border-t-0"
      @click="mapService.zoomOut()"
    >
      <Minus class="size-4" strokeWidth="2" />
    </MapControlButton>
  </div>
</template>
