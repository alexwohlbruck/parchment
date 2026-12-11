import { useDevicesStore } from '@/stores/devices/devices.store'
import { registerRealtimeHandlers } from '@/services/realtime/realtime-events'
import type { DeviceWire } from '@/types/devices.types'

function isDeviceWire(v: unknown): v is DeviceWire {
  const o = v as Record<string, unknown> | null
  return !!o && typeof o.id === 'string' && typeof o.platform === 'string'
}

function loaded() {
  const store = useDevicesStore()
  return store.loaded ? store : null
}

registerRealtimeHandlers('devices', {
  'device:updated': (payload) => {
    if (isDeviceWire(payload)) void loaded()?.upsert(payload)
  },
  'device:removed': (payload) => {
    const deviceId = (payload as { deviceId?: unknown } | null)?.deviceId
    if (typeof deviceId === 'string') loaded()?.forget(deviceId)
  },
  'device:primary-changed': (payload) => {
    const id = (payload as { primaryDeviceId?: unknown } | null)?.primaryDeviceId
    if (id === null || typeof id === 'string') loaded()?.setPrimary(id)
  },
  'realtime:reconnected': () => {
    void loaded()?.load().catch((err) => console.warn('[devices] refetch failed', err))
  },
})
