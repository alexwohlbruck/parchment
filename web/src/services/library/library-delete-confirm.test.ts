import { describe, test, expect, beforeEach, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { api } from '@/lib/api'
import { useRoutesService } from '@/services/library/routes.service'
import { useSavedTripsService } from '@/services/library/saved-trips.service'
import { useRoutesStore } from '@/stores/library/routes.store'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'
import type { Route } from '@/types/routes.types'
import type { SavedTrip } from '@/types/saved-trip.types'

const confirm = vi.fn()

vi.mock('@/services/app.service', () => ({ useAppService: () => ({ confirm }) }))
vi.mock('@/lib/api', () => ({ api: { delete: vi.fn(async () => ({})), get: vi.fn() } }))
vi.mock('@/lib/i18n', () => ({
  translate: (key: string, named?: Record<string, unknown>) =>
    named?.name !== undefined ? `${key}:${named.name}` : key,
  storedLocale: { value: 'en-US' },
}))

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
  vi.mocked(api.delete).mockClear()
  confirm.mockReset()
})

describe('deleting a route', () => {
  beforeEach(() => {
    useRoutesStore().setRoutes([{ id: 'r1', name: 'Loop', scheme: 'server-key' } as Route])
  })

  test('asks first, naming the route, and keeps it when cancelled', async () => {
    confirm.mockResolvedValue(false)

    expect(await useRoutesService().confirmAndDeleteRoute('r1')).toBe(false)
    expect(confirm).toHaveBeenCalledWith(
      expect.objectContaining({ title: 'library.dialog.deleteRoute.title:Loop', destructive: true }),
    )
    expect(api.delete).not.toHaveBeenCalled()
    expect(useRoutesStore().routes).toHaveLength(1)
  })

  test('deletes once confirmed', async () => {
    confirm.mockResolvedValue(true)

    expect(await useRoutesService().confirmAndDeleteRoute('r1')).toBe(true)
    expect(api.delete).toHaveBeenCalledWith('/library/routes/r1')
    expect(useRoutesStore().routes).toEqual([])
  })
})

describe('deleting a trip', () => {
  beforeEach(() => {
    useSavedTripsStore().setTrips([{ id: 't1', name: 'Commute' } as SavedTrip])
  })

  test('asks first and keeps the trip when cancelled', async () => {
    confirm.mockResolvedValue(false)

    expect(await useSavedTripsService().confirmAndDeleteTrip('t1')).toBe(false)
    expect(confirm).toHaveBeenCalledWith(
      expect.objectContaining({ title: 'library.dialog.deleteTrip.title:Commute' }),
    )
    expect(api.delete).not.toHaveBeenCalled()
  })

  test('deletes once confirmed', async () => {
    confirm.mockResolvedValue(true)

    expect(await useSavedTripsService().confirmAndDeleteTrip('t1')).toBe(true)
    expect(api.delete).toHaveBeenCalledWith('/library/trips/t1')
  })
})
