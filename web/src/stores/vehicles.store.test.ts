import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { UserVehicle } from '@/types/trip.types'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { api } from '@/lib/api'

vi.mock('@/lib/api', () => ({
  api: { get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

const vehicle = (overrides: Partial<UserVehicle> = {}) =>
  ({ id: 'v1', type: 'car', isActive: false, ...overrides }) as UserVehicle

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
  vi.clearAllMocks()
})

describe('vehicles store', () => {
  test('fetchVehicles loads the list', async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: { vehicles: [vehicle()] } })
    const store = useVehiclesStore()
    await store.fetchVehicles()
    expect(api.get).toHaveBeenCalledWith('/vehicles/')
    expect(store.vehicles).toEqual([vehicle()])
    expect(store.loading).toBe(false)
    expect(store.error).toBeNull()
  })

  test('fetchVehicles keeps the list and records the message on failure', async () => {
    const store = useVehiclesStore()
    store.vehicles = [vehicle()]
    vi.mocked(api.get).mockRejectedValueOnce(new Error('boom'))
    await store.fetchVehicles()
    expect(store.vehicles).toEqual([vehicle()])
    expect(store.error).toBe('boom')
    expect(store.loading).toBe(false)
  })

  test('createVehicle adds it and deactivates others of the same mode', async () => {
    const store = useVehiclesStore()
    store.vehicles = [vehicle({ id: 'old', isActive: true })]
    const created = vehicle({ id: 'new', isActive: true })
    vi.mocked(api.post).mockResolvedValueOnce({ data: { vehicle: created } })
    const result = await store.createVehicle({ type: 'car', name: 'New' })
    expect(api.post).toHaveBeenCalledWith('/vehicles/', { type: 'car', name: 'New' })
    expect(result).toEqual(created)
    expect(store.vehicles.map(v => [v.id, v.isActive])).toEqual([
      ['old', false],
      ['new', true],
    ])
  })

  test('updateVehicle replaces the row', async () => {
    const store = useVehiclesStore()
    store.vehicles = [vehicle()]
    const updated = vehicle({ name: 'Renamed' } as Partial<UserVehicle>)
    vi.mocked(api.patch).mockResolvedValueOnce({ data: { vehicle: updated } })
    await store.updateVehicle('v1', { name: 'Renamed' })
    expect(api.patch).toHaveBeenCalledWith('/vehicles/v1', { name: 'Renamed' })
    expect(store.vehicles).toEqual([updated])
  })

  test('deleteVehicle removes it, then refetches', async () => {
    const store = useVehiclesStore()
    store.vehicles = [vehicle(), vehicle({ id: 'v2' })]
    vi.mocked(api.delete).mockResolvedValueOnce({})
    vi.mocked(api.get).mockResolvedValueOnce({
      data: { vehicles: [vehicle({ id: 'v2', isActive: true })] },
    })
    await store.deleteVehicle('v1')
    expect(api.delete).toHaveBeenCalledWith('/vehicles/v1')
    expect(api.get).toHaveBeenCalledWith('/vehicles/')
    expect(store.vehicles).toEqual([vehicle({ id: 'v2', isActive: true })])
  })

  test('setActiveVehicle activates, then refetches', async () => {
    const store = useVehiclesStore()
    const active = vehicle({ isActive: true })
    vi.mocked(api.post).mockResolvedValueOnce({ data: { vehicle: active } })
    vi.mocked(api.get).mockResolvedValueOnce({ data: { vehicles: [active] } })
    expect(await store.setActiveVehicle('v1')).toEqual(active)
    expect(api.post).toHaveBeenCalledWith('/vehicles/v1/activate')
    expect(store.vehicles).toEqual([active])
  })

  test('updateVehicleLocation sends the point and its source', async () => {
    const store = useVehiclesStore()
    store.vehicles = [vehicle()]
    const moved = vehicle({ locationUpdatedAt: '2026-01-01T00:00:00Z' } as Partial<UserVehicle>)
    vi.mocked(api.put).mockResolvedValueOnce({ data: { vehicle: moved } })
    await store.updateVehicleLocation('v1', { lat: 1, lng: 2 })
    expect(api.put).toHaveBeenCalledWith('/vehicles/v1/location', {
      lat: 1,
      lng: 2,
      source: 'manual',
    })
    expect(store.vehicles).toEqual([moved])
  })
})
