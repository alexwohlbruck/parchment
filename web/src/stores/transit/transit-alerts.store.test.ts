import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { ServiceAlert } from '@/types/transit.types'
import { useTransitAlertsStore } from '@/stores/transit/transit-alerts.store'
import { api } from '@/lib/api'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

const alert = { id: 'a1' } as unknown as ServiceAlert

beforeEach(() => {
  setActivePinia(createPinia())
  vi.clearAllMocks()
})

describe('transit alerts store', () => {
  test('asks for nothing when the query names no ids', async () => {
    const store = useTransitAlertsStore()
    expect(await store.fetchAlerts({ feedId: '5' })).toEqual([])
    expect(api.get).not.toHaveBeenCalled()
  })

  test('sends ids as comma-joined params and caches the answer', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: { alerts: [alert] } })
    const store = useTransitAlertsStore()
    const query = {
      feedId: '5',
      routeIds: ['R', 'N'],
      stopIds: ['R16'],
      tripIds: ['t1'],
      includeUpcoming: true,
    }
    expect(await store.fetchAlerts(query)).toEqual([alert])
    expect(api.get).toHaveBeenCalledWith('/transit/alerts', {
      params: {
        feedId: '5',
        routeIds: 'R,N',
        stopIds: 'R16',
        tripIds: 't1',
        includeUpcoming: 'true',
      },
    })
    expect(await store.fetchAlerts({ ...query, routeIds: ['N', 'R'] })).toEqual([alert])
    expect(api.get).toHaveBeenCalledTimes(1)
    expect(store.peek(query)).toEqual([alert])
  })

  test('shares one request between concurrent callers', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: { alerts: [alert] } })
    const store = useTransitAlertsStore()
    const [a, b] = await Promise.all([
      store.fetchAlerts({ routeIds: ['R'] }),
      store.fetchAlerts({ routeIds: ['R'] }),
    ])
    expect(a).toEqual([alert])
    expect(b).toEqual([alert])
    expect(api.get).toHaveBeenCalledTimes(1)
  })

  test('answers empty and caches it when the request fails', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('down'))
    const store = useTransitAlertsStore()
    expect(await store.fetchAlerts({ routeIds: ['R'] })).toEqual([])
    expect(await store.fetchAlerts({ routeIds: ['R'] })).toEqual([])
    expect(api.get).toHaveBeenCalledTimes(1)
  })
})
