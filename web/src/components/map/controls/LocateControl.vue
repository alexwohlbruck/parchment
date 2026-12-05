<script setup lang="ts">
import { computed } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import MapControlButton from './MapControlButton.vue'
import { Locate, LocateOff, Loader2 } from 'lucide-vue-next'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { useGeolocationService } from '@/services/device/geolocation.service'
import { ControlVisibility } from '@/types/map.types'

const { t } = useI18n()
const mapService = useMapService()
const mapStore = useMapStore()
const geolocation = useGeolocationService()
const { controlSettings } = storeToRefs(mapStore)

const isVisible = computed(() => {
  return controlSettings.value.locate === ControlVisibility.ALWAYS
})

const isDenied = computed(() => geolocation.permissionState.value === 'denied')
const isWaiting = computed(() => {
  return geolocation.permissionState.value === 'prompt' && !geolocation.hasLocation.value
})
</script>

<template>
  <div v-if="isVisible" class="flex flex-col">
    <MapControlButton
      :label="t('settings.mapSettings.controls.locate')"
      variant="default"
      size="icon-sm"
      class="rounded-md size-11"
      :disabled="isDenied"
      @click="mapService.locate()"
    >
      <LocateOff v-if="isDenied" class="size-5" strokeWidth="2" />
      <Loader2 v-else-if="isWaiting" class="size-5 animate-spin" strokeWidth="2" />
      <Locate v-else class="size-5" strokeWidth="2" />
    </MapControlButton>
  </div>
</template>
