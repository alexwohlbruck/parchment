import type { ResponseError } from '@/lib/network-errors'
import { ref, computed, markRaw } from 'vue'
import { defineStore } from 'pinia'
import { useStorage } from '@vueuse/core'
import * as vehiclesService from '@/services/vehicles/vehicles.service'
import type {
  VehicleChanges,
  VehicleDraft,
  VehicleLocationSource,
} from '@/services/vehicles/vehicles.service'
import {
  getNetworkErrorKind,
  isQuietNetworkError,
} from '@/lib/network-errors'
import type { UserVehicle, LocationStaleness } from '@/types/trip.types'
import type { MapEvents } from '@/types/map.types'
import { getRoutingMode } from '@/lib/transit/vehicle-mode-mapping'
import type { AccountScope } from '@/types/account-scope.types'

export interface VehiclePickSession {
  handler: ((data: MapEvents['click']) => void) | null
  /** Whether the panel was collapsed instead of navigating away. */
  panelWasHidden: boolean
  /** Where to navigate after pick or cancel for dialog routes. */
  returnTo: string | null
}

export const useVehiclesStore = defineStore('vehicles', () => {
  // Persisted: trip planning reads these, and a cold or offline start
  // otherwise has no vehicles at all.
  const vehicles = useStorage<UserVehicle[]>('vehicles', [])
  const loading = ref(false)
  const error = ref<string | null>(null)

  /** When set, the map is in "pick location" mode for this vehicle */
  const pickingLocationForVehicleId = ref<string | null>(null)

  /** The pick-on-map session in progress, kept out of reactive state. */
  const pickSession: VehiclePickSession = markRaw({
    handler: null,
    panelWasHidden: false,
    returnTo: null,
  })

  const pickingVehicle = computed(() =>
    pickingLocationForVehicleId.value
      ? vehicles.value.find((v) => v.id === pickingLocationForVehicleId.value) ?? null
      : null,
  )

  const activeVehicles = computed(() =>
    vehicles.value.filter((v) => v.isActive),
  )

  function getLocationStaleness(vehicle: UserVehicle): LocationStaleness {
    if (!vehicle.locationUpdatedAt) return 'unknown'
    const ageMs = Date.now() - new Date(vehicle.locationUpdatedAt).getTime()
    const hours = ageMs / (1000 * 60 * 60)
    if (hours < 2) return 'fresh'
    if (hours < 24) return 'aging'
    if (hours < 168) return 'stale' // 7 days
    return 'very-stale'
  }

  async function fetchVehicles() {
    loading.value = true
    error.value = null
    try {
      vehicles.value = await vehiclesService.fetchVehicles()
    } catch (caught) {
      const e = caught as ResponseError
      // Offline isn't an error to show — the cached list stands.
      if (isQuietNetworkError(getNetworkErrorKind(e))) return
      error.value = e.message || 'Failed to fetch vehicles'
    } finally {
      loading.value = false
    }
  }

  async function createVehicle(data: VehicleDraft) {
    const vehicle = await vehiclesService.createVehicle(data)
    vehicles.value.push(vehicle)

    // If the new vehicle was auto-activated, deactivate other same-mode vehicles locally
    if (vehicle.isActive) {
      const mode = getRoutingMode(vehicle.type)
      vehicles.value.forEach((v) => {
        if (
          v.id !== vehicle.id &&
          getRoutingMode(v.type) === mode &&
          v.isActive
        ) {
          v.isActive = false
        }
      })
    }

    return vehicle
  }

  async function updateVehicle(vehicleId: string, data: VehicleChanges) {
    const vehicle = await vehiclesService.updateVehicle(vehicleId, data)
    const idx = vehicles.value.findIndex((v) => v.id === vehicleId)
    if (idx !== -1) vehicles.value[idx] = vehicle
    return vehicle
  }

  async function deleteVehicle(vehicleId: string) {
    await vehiclesService.deleteVehicle(vehicleId)
    vehicles.value = vehicles.value.filter((v) => v.id !== vehicleId)
    // Refresh to pick up any auto-promoted active vehicle
    await fetchVehicles()
  }

  async function setActiveVehicle(vehicleId: string) {
    const vehicle = await vehiclesService.activateVehicle(vehicleId)
    // Refresh all vehicles to get updated isActive states
    await fetchVehicles()
    return vehicle
  }

  async function updateVehicleLocation(
    vehicleId: string,
    location: { lat: number; lng: number },
    source: VehicleLocationSource = 'manual',
  ) {
    const vehicle = await vehiclesService.putVehicleLocation(
      vehicleId,
      location,
      source,
    )
    const idx = vehicles.value.findIndex((v) => v.id === vehicleId)
    if (idx !== -1) vehicles.value[idx] = vehicle
    return vehicle
  }

  function clear() {
    vehicles.value = []
    error.value = null
  }

  return {
    vehicles,
    loading,
    error,
    pickingLocationForVehicleId,
    pickingVehicle,
    pickSession,
    activeVehicles,
    getLocationStaleness,
    fetchVehicles,
    createVehicle,
    updateVehicle,
    deleteVehicle,
    setActiveVehicle,
    updateVehicleLocation,
    clear,
  }
})

export const vehiclesAccountScope: AccountScope = {
  storageKeys: ['vehicles'],
  storeId: useVehiclesStore.$id,
  clear: () => useVehiclesStore().clear(),
}
