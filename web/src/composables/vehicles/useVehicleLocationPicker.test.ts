import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { MapEvents } from '@/types/map.types'
import { mapEventBus } from '@/lib/event-bus'
import { useAppStore } from '@/stores/app.store'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { useVehicleLocationPicker } from './useVehicleLocationPicker'

const router = vi.hoisted(() => ({
  push: vi.fn(),
  currentRoute: { value: { matched: [{}, {}], name: 'lookout', meta: {} as { dialog?: boolean } } },
}))
const service = vi.hoisted(() => ({ putVehicleLocation: vi.fn() }))

vi.mock('vue-router', () => ({ useRouter: () => router }))
vi.mock('@/services/vehicles/vehicles.service', () => service)

const click = { lngLat: { lat: 1, lng: 2 } } as MapEvents['click']
const fallback = vi.fn()

beforeEach(() => {
  setActivePinia(createPinia())
  localStorage.clear()
  vi.clearAllMocks()
  service.putVehicleLocation.mockResolvedValue({ id: 'v1' })
  router.currentRoute.value = { matched: [{}, {}], name: 'lookout', meta: {} }
  mapEventBus.on('click', fallback)
  return () => {
    useVehicleLocationPicker().cancel()
    mapEventBus.off('click', fallback)
  }
})

describe('vehicle location picker', () => {
  test('from a panel: hides it, takes the next map click, saves and restores', async () => {
    const { startPicking } = useVehicleLocationPicker()
    startPicking('v1')
    expect(useVehiclesStore().pickingLocationForVehicleId).toBe('v1')
    expect(useAppStore().leftSheetHidden).toBe(true)
    expect(router.push).not.toHaveBeenCalled()

    mapEventBus.emit('click', click)
    await vi.waitFor(() => expect(useVehiclesStore().pickingLocationForVehicleId).toBeNull())
    expect(fallback).not.toHaveBeenCalled()
    expect(service.putVehicleLocation).toHaveBeenCalledWith('v1', { lat: 1, lng: 2 }, 'manual')
    expect(useAppStore().leftSheetHidden).toBe(false)

    mapEventBus.emit('click', click)
    expect(fallback).toHaveBeenCalledTimes(1)
  })

  test('from a dialog route: leaves for the map and returns once cancelled', () => {
    router.currentRoute.value = { matched: [{}, {}], name: 'settings', meta: { dialog: true } }
    const { startPicking } = useVehicleLocationPicker()
    startPicking('v1', '/settings/vehicles')
    expect(router.push).toHaveBeenCalledWith('/')
    expect(useAppStore().leftSheetHidden).toBe(false)

    useVehicleLocationPicker().cancel()
    expect(router.push).toHaveBeenLastCalledWith('/settings/vehicles')
    expect(useVehiclesStore().pickingLocationForVehicleId).toBeNull()
    mapEventBus.emit('click', click)
    expect(service.putVehicleLocation).not.toHaveBeenCalled()
  })

  test('Set location saves the point under the crosshair, and nothing once the pick is over', async () => {
    const { startPicking, pickAt } = useVehicleLocationPicker()
    startPicking('v1')
    pickAt({ lat: 3, lng: 4 })
    await vi.waitFor(() => expect(useVehiclesStore().pickingLocationForVehicleId).toBeNull())
    expect(service.putVehicleLocation).toHaveBeenCalledWith('v1', { lat: 3, lng: 4 }, 'manual')

    pickAt({ lat: 5, lng: 6 })
    expect(service.putVehicleLocation).toHaveBeenCalledTimes(1)
  })
})
