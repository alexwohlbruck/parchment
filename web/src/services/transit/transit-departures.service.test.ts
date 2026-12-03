import { beforeEach, describe, expect, test, vi } from 'vitest'
import { api } from '@/lib/api'
import { fetchDeparturesNear, runsAfter } from './transit-departures.service'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

beforeEach(() => vi.clearAllMocks())

const at = Date.UTC(2026, 0, 1, 12)

describe('fetchDeparturesNear', () => {
  test('asks for boards within 50 m from the given time', async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] })
    await fetchDeparturesNear({ lat: 1, lng: 2, n: 60, fromMs: at })
    expect(api.get).toHaveBeenCalledWith('/transit/departures', {
      params: { lat: 1, lng: 2, radius: 50, n: 60, time: '2026-01-01T12:00:00.000Z' },
    })
  })
})

describe('runsAfter', () => {
  const segment = {
    departureStop: { location: { lat: 1, lng: 2 } },
    lineName: 'R',
    directionId: 1,
  }
  const departure = (minutes: number, extra: Record<string, unknown> = {}) => ({
    departureTime: new Date(at + minutes * 60_000).toISOString(),
    route: { shortName: 'R' },
    directionId: '1',
    ...extra,
  })

  test('keeps later runs of the same line and direction, soonest first', async () => {
    vi.mocked(api.get).mockResolvedValueOnce({
      data: [
        {
          departures: [
            departure(20),
            departure(5),
            departure(-5),
            departure(8, { route: { shortName: 'N' } }),
            departure(9, { directionId: '0' }),
            departure(10, { cancelled: true }),
          ],
        },
      ],
    })
    const runs = await runsAfter(segment, at)
    expect(api.get).toHaveBeenCalledWith('/transit/departures', {
      params: { lat: 1, lng: 2, radius: 50, n: 20, time: '2026-01-01T12:00:00.000Z' },
    })
    expect(runs.map(r => (r.departureMs - at) / 60_000)).toEqual([5, 20])
  })

  test('answers empty when the request fails', async () => {
    vi.mocked(api.get).mockRejectedValueOnce(new Error('down'))
    expect(await runsAfter(segment, at)).toEqual([])
  })
})
