import { beforeEach, describe, expect, test, vi } from 'vitest'
import { api } from '@/lib/api'
import { fetchRouteShape } from '@/services/transit/transit-shapes.service'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

beforeEach(() => vi.clearAllMocks())

describe('fetchRouteShape', () => {
  test('asks for the route within its feed and returns the coordinates', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: { coordinates: [[1, 2], [3, 4]] } })
    expect(await fetchRouteShape('mta', 'A')).toEqual([[1, 2], [3, 4]])
    expect(api.get).toHaveBeenCalledWith('/transit/shapes', {
      params: { feedId: 'mta', routeId: 'A' },
    })
  })

  test('a feed without a shape gives an empty path', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: {} })
    expect(await fetchRouteShape('mta', 'A')).toEqual([])
  })
})
