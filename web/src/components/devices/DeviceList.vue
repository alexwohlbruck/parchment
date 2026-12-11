<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { usePrimaryNotice } from '@/composables/devices/usePrimaryNotice'
import { useMapService } from '@/services/map/map.service'
import { AppRoute } from '@/router/app-route'
import type { DeviceView } from '@/lib/devices/devices'
import { Spinner } from '@/components/ui/spinner'
import { SmartphoneIcon } from 'lucide-vue-next'
import DeviceRow from './DeviceRow.vue'

const { t } = useI18n()
const router = useRouter()
const mapService = useMapService()
const store = useDevicesStore()
const { sorted, loaded } = storeToRefs(store)
const { warning } = usePrimaryNotice()

onMounted(() => {
  store.listOpen = true
  store.load().catch((err) => console.warn('[devices] load failed', err))
})
onUnmounted(() => {
  store.listOpen = false
})

function showOnMap(device: DeviceView) {
  if (device.location) {
    mapService.flyTo({ center: [device.location.lng, device.location.lat], zoom: 15 })
  }
}

function open(device: DeviceView) {
  showOnMap(device)
  router.push({ name: AppRoute.DEVICE_DETAIL, params: { id: device.id } })
}
</script>

<template>
  <div v-if="!loaded" class="flex justify-center py-8">
    <Spinner class="size-6" />
  </div>

  <div v-else-if="sorted.length === 0" class="py-8 text-center">
    <SmartphoneIcon class="mx-auto mb-3 size-10 text-muted-foreground/50" />
    <p class="text-sm text-muted-foreground max-w-xs mx-auto">{{ t('friends.devices.empty') }}</p>
  </div>

  <div v-else class="flex flex-col gap-2">
    <p v-if="warning" class="rounded-lg bg-amber-500/10 px-3 py-2 text-xs text-amber-700 dark:text-amber-400">
      {{ warning }}
    </p>
    <p class="text-xs text-muted-foreground px-1">{{ t('friends.devices.title') }}</p>
    <DeviceRow
      v-for="device in sorted"
      :key="device.id"
      :device="device"
      @open="open(device)"
      @show-on-map="showOnMap(device)"
    />
  </div>
</template>
