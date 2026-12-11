import { computed, ref, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import { useAuthStore } from '@/stores/auth.store'
import { getSeed } from '@/lib/identity/key-storage'
import { decryptDeviceInfo, decryptDeviceLocation } from '@/lib/identity/device-encryption'
import { openDevice, sortDevices, type DeviceView } from '@/lib/devices/devices'
import { isWaiting } from '@/lib/friends/location-request'
import { REQUEST_TIMEOUT_MS } from '@/lib/friends/friend-location'
import { fetchDevices, locateDevice, removeDevice } from '@/services/devices/devices.service'
import type { DeviceWire, PushAvailability, RequestAnswer } from '@/types/devices.types'
import type { AccountScope } from '@/types/account-scope.types'

/** The user's signed-in app installs, opened with their seed. The web is never one of them. */
export const useDevicesStore = defineStore('devices', () => {
  const authStore = useAuthStore()

  const devices = shallowRef<DeviceView[]>([])
  const push = ref<PushAvailability>({ ios: false, android: false })
  const loaded = ref(false)
  const locating = shallowRef<Record<string, RequestAnswer>>({})
  /** The Devices tab is open, so every device is on the map. */
  const listOpen = ref(false)
  /** The device whose page is open, drawn even with the Friends layer off. */
  const openDeviceId = ref<string | null>(null)

  const sorted = computed(() => sortDevices(devices.value))
  const primary = computed(() => devices.value.find((d) => d.isPrimary) ?? null)

  async function opener() {
    const seed = await getSeed()
    const userId = authStore.me?.id
    return (wire: DeviceWire): DeviceView =>
      openDevice(wire, {
        info: (w) => {
          if (!seed || !userId) throw new Error('No identity')
          return decryptDeviceInfo({ seed, userId, deviceId: w.id, envelope: w.encryptedInfo! })
        },
        location: (w) => {
          if (!seed || !userId) throw new Error('No identity')
          return decryptDeviceLocation({
            seed,
            userId,
            deviceId: w.id,
            nonce: w.locationNonce!,
            envelope: w.encryptedLocation!,
          })
        },
      })
  }

  async function load() {
    const [response, open] = await Promise.all([fetchDevices(), opener()])
    devices.value = response.devices.map(open)
    push.value = response.push
    loaded.value = true
  }

  async function upsert(wire: DeviceWire) {
    const view = (await opener())(wire)
    const others = devices.value
      .filter((d) => d.id !== view.id)
      .map((d) => (view.isPrimary && d.isPrimary ? { ...d, isPrimary: false } : d))
    devices.value = [...others, view]
  }

  function forget(deviceId: string) {
    devices.value = devices.value.filter((d) => d.id !== deviceId)
  }

  function setPrimary(deviceId: string | null) {
    devices.value = devices.value.map((d) =>
      d.isPrimary === (d.id === deviceId) ? d : { ...d, isPrimary: d.id === deviceId },
    )
  }

  async function remove(deviceId: string) {
    await removeDevice(deviceId)
    forget(deviceId)
  }

  /** Ask a device for a fresh report; "Updating…" shows until it lands or 20 s pass. */
  async function locate(deviceId: string): Promise<RequestAnswer> {
    const answer = await locateDevice(deviceId)
    if (isWaiting(answer.status)) {
      locating.value = { ...locating.value, [deviceId]: answer }
      setTimeout(() => {
        if (locating.value[deviceId] !== answer) return
        const { [deviceId]: _, ...rest } = locating.value
        locating.value = rest
      }, REQUEST_TIMEOUT_MS)
    }
    return answer
  }

  function clear() {
    devices.value = []
    push.value = { ios: false, android: false }
    locating.value = {}
    loaded.value = false
    listOpen.value = false
    openDeviceId.value = null
  }

  return {
    devices,
    sorted,
    primary,
    push,
    loaded,
    locating,
    listOpen,
    openDeviceId,
    load,
    upsert,
    forget,
    setPrimary,
    remove,
    locate,
    clear,
  }
})

export const devicesAccountScope: AccountScope = {
  storeId: useDevicesStore.$id,
  clear: () => useDevicesStore().clear(),
}
