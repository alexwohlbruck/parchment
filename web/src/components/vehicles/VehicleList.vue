<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { useVehicleLocationPicker } from '@/composables/vehicles/useVehicleLocationPicker'
import { useMapService } from '@/services/map/map.service'
import type { UserVehicle } from '@/types/trip.types'
import { AppRoute } from '@/router/app-route'
import { Button } from '@/components/ui/button'
import { MapPinIcon, SettingsIcon } from 'lucide-vue-next'
import VehicleListRow from './VehicleListRow.vue'

const router = useRouter()
const vehiclesStore = useVehiclesStore()
const mapService = useMapService()
const { startPicking } = useVehicleLocationPicker()
const { vehicles, loading } = storeToRefs(vehiclesStore)

function formatRelativeTime(dateStr: string): string {
  const ms = Date.now() - new Date(dateStr).getTime()
  const minutes = Math.floor(ms / 60000)
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes}m ago`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.floor(hours / 24)
  return `${days}d ago`
}

function getLocationLabel(vehicle: UserVehicle): string {
  if (!vehicle.lastKnownLocation) return 'No location'
  if (!vehicle.locationUpdatedAt) return 'Location set'
  return `Updated ${formatRelativeTime(vehicle.locationUpdatedAt)}`
}

const isLocationFresh = (vehicle: UserVehicle) => {
  const staleness = vehiclesStore.getLocationStaleness(vehicle)
  return staleness === 'fresh' || staleness === 'aging'
}

const trackedVehicles = computed(() =>
  vehicles.value.filter((v) => v.lastKnownLocation),
)

const untrackedVehicles = computed(() =>
  vehicles.value.filter((v) => !v.lastKnownLocation),
)

function openDetail(vehicle: UserVehicle) {
  router.push({
    name: AppRoute.TRACKER_DETAIL,
    params: { id: vehicle.id },
  })
}

function handleSetLocation(vehicle: UserVehicle) {
  startPicking(vehicle.id, '/lookout')
}

function handleCenterOnMap(vehicle: UserVehicle) {
  if (!vehicle.lastKnownLocation) return
  mapService.flyTo({
    center: [vehicle.lastKnownLocation.lng, vehicle.lastKnownLocation.lat],
    zoom: 15,
  })
}

async function handleActivate(vehicle: UserVehicle) {
  await vehiclesStore.setActiveVehicle(vehicle.id)
}

function goToSettings() {
  router.push({ name: AppRoute.NAVIGATION_SETTINGS, hash: '#vehicles' })
}
</script>

<template>
  <!-- Empty state -->
  <div v-if="!loading && vehicles.length === 0" class="py-8 text-center">
    <MapPinIcon class="mx-auto mb-3 size-10 text-muted-foreground/50" />
    <p class="text-sm text-muted-foreground mb-3">
      No trackers yet. Add vehicles in settings to track their locations on the map.
    </p>
    <Button variant="outline" size="sm" @click="goToSettings">
      <SettingsIcon class="size-4 mr-1.5" />
      Add vehicles
    </Button>
  </div>

  <!-- Tracker list -->
  <div v-else class="space-y-1">
    <VehicleListRow
      v-for="vehicle in trackedVehicles"
      :key="vehicle.id"
      :vehicle="vehicle"
      :location-label="getLocationLabel(vehicle)"
      :location-fresh="isLocationFresh(vehicle)"
      @open="openDetail(vehicle)"
      @center-on-map="handleCenterOnMap(vehicle)"
      @set-location="handleSetLocation(vehicle)"
      @activate="handleActivate(vehicle)"
      @manage="goToSettings"
    />

    <template v-if="untrackedVehicles.length">
      <p v-if="trackedVehicles.length" class="text-xs font-medium text-muted-foreground mt-4 mb-1.5 px-1">No location</p>
      <VehicleListRow
        v-for="vehicle in untrackedVehicles"
        :key="vehicle.id"
        :vehicle="vehicle"
        @open="openDetail(vehicle)"
        @set-location="handleSetLocation(vehicle)"
        @activate="handleActivate(vehicle)"
        @manage="goToSettings"
      />
    </template>
  </div>
</template>
