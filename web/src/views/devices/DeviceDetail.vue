<script setup lang="ts">
import { computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { useDevice } from '@/composables/devices/useDevice'
import { useMapService } from '@/services/map/map.service'
import { useDirectionsService } from '@/services/directions/directions.service'
import { AppRoute } from '@/router/app-route'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import { Spinner } from '@/components/ui/spinner'
import { ArrowRightIcon, BatteryChargingIcon, RefreshCwIcon, TrashIcon } from 'lucide-vue-next'
import DeviceDisc from '@/components/devices/DeviceDisc.vue'

const props = defineProps<{ id: string }>()

const { t } = useI18n()
const router = useRouter()
const store = useDevicesStore()
const mapService = useMapService()
const directionsService = useDirectionsService()
const { devices, loaded } = storeToRefs(store)

const device = computed(() => devices.value.find((d) => d.id === props.id))
const { name, model, fresh, lastReportAgo, updating, battery, locate, remove } = useDevice(device)

const platform = computed(() => {
  const d = device.value
  if (!d) return ''
  const os = d.platform === 'ios' ? (d.formFactor === 'tablet' ? 'iPadOS' : 'iOS') : 'Android'
  return d.osVersion ? `${os} ${d.osVersion}` : os
})

function getDirections() {
  const location = device.value?.location
  if (!location) return
  const { lat, lng } = location
  directionsService.directionsTo({
    lngLat: { lng, lat },
    place: {
      id: `device-${props.id}`,
      name: { value: name.value, sourceId: '' },
      geometry: { value: { type: 'point' as const, center: { lat, lng } }, sourceId: '' },
      externalIds: {},
      address: null,
      placeType: { value: 'device', sourceId: '' },
    },
  })
  router.push({ name: AppRoute.DIRECTIONS })
}

async function handleRemove() {
  if (await remove()) router.push({ name: AppRoute.LOOKOUT })
}

watch(() => props.id, (id) => (store.openDeviceId = id), { immediate: true })

onMounted(async () => {
  if (!loaded.value) await store.load().catch(() => undefined)
  const location = device.value?.location
  if (location) mapService.flyTo({ center: [location.lng, location.lat], zoom: 15 })
})

onUnmounted(() => {
  if (store.openDeviceId === props.id) store.openDeviceId = null
})

watch([loaded, device], ([isLoaded, d]) => {
  if (isLoaded && !d) router.push({ name: AppRoute.LOOKOUT })
})
</script>

<template>
  <div v-if="!device" class="min-h-full flex items-center justify-center">
    <Spinner class="size-6" />
  </div>

  <div v-else class="min-h-full px-4 pt-2 pb-4">
    <div class="flex flex-col items-center pt-2 pb-5">
      <DeviceDisc :form-factor="device.formFactor" :fresh="fresh" :battery="battery" :size="80" />
      <p class="text-xl font-semibold mt-3">{{ name }}</p>
      <p v-if="model && model !== name" class="text-sm text-muted-foreground">{{ model }}</p>

      <div
        class="mt-2.5 inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium"
        :class="fresh
          ? 'bg-forest-500/10 text-forest-700 dark:text-forest-400'
          : 'bg-muted text-muted-foreground'"
      >
        <template v-if="updating">
          <Spinner class="size-3" />
          {{ t('friends.devices.updating') }}
        </template>
        <template v-else-if="lastReportAgo">
          {{ fresh ? t('friends.detail.recentlySeen') : t('friends.detail.lastSeen') }} &middot; {{ lastReportAgo }}
        </template>
        <template v-else>{{ t('friends.devices.noLocation') }}</template>
      </div>

      <div class="flex items-center gap-2 mt-4 w-full">
        <Button class="flex-1 gap-2" :disabled="!device.location" @click="getDirections">
          <ArrowRightIcon class="size-4" />
          {{ t('friends.detail.directions') }}
        </Button>
        <Button variant="outline" class="flex-1 gap-2" :disabled="updating" @click="locate">
          <RefreshCwIcon class="size-4" />
          {{ t('friends.devices.update') }}
        </Button>
      </div>
    </div>

    <Separator />

    <dl class="grid grid-cols-2 gap-x-4 gap-y-1.5 py-3 text-xs">
      <template v-if="battery != null">
        <dt class="text-muted-foreground">{{ t('friends.detail.battery') }}</dt>
        <dd class="text-right tabular-nums flex items-center justify-end gap-1">
          <BatteryChargingIcon v-if="device.location?.batteryCharging" class="size-3 text-forest-500" />
          {{ t('friends.devices.battery', { n: battery }) }}
        </dd>
      </template>
      <dt class="text-muted-foreground">{{ t('friends.devices.lastReport') }}</dt>
      <dd class="text-right">{{ lastReportAgo ?? t('friends.devices.noLocation') }}</dd>
      <dt class="text-muted-foreground">{{ t('friends.devices.system') }}</dt>
      <dd class="text-right">{{ platform }}</dd>
      <template v-if="device.appVersion">
        <dt class="text-muted-foreground">{{ t('friends.devices.appVersion') }}</dt>
        <dd class="text-right tabular-nums">{{ device.appVersion }}</dd>
      </template>
    </dl>

    <Separator />

    <Button variant="ghost" class="w-full mt-3 text-destructive gap-2" @click="handleRemove">
      <TrashIcon class="size-4" />
      {{ t('friends.devices.remove') }}
    </Button>
  </div>
</template>
