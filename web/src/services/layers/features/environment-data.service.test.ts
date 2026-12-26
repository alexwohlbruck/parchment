import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'

const { get, settled } = vi.hoisted(() => ({
  get: vi.fn(async () => ({ data: { type: 'FeatureCollection', features: [{}] } })),
  settled: vi.fn(),
}))
vi.mock('@/lib/api', () => ({ api: { get } }))
vi.mock('@/lib/map/camera/view-settled', () => ({ onViewSettled: settled }))

import { useEnvironmentDataService } from './environment-data.service'

function host() {
  const source = { setData: vi.fn() }
  const map = { getSource: () => source }
  const strategy = { mapInstance: map, getBounds: () => ({ west: 0, south: 0, east: 1, north: 1 }) } as unknown as MapStrategy
  return { map, source, strategy }
}

beforeEach(() => { vi.useFakeTimers() })
afterEach(() => { vi.useRealTimers(); vi.clearAllMocks() })

describe('environment data', () => {
  it('moves over to the map of another engine, with one refresh timer', async () => {
    const stop = vi.fn()
    settled.mockReturnValue(stop)
    const service = useEnvironmentDataService()
    const [first, second] = [host(), host()]
    service.initializeEnvironmentData(first.strategy)
    service.initializeEnvironmentData(first.strategy)
    expect(settled).toHaveBeenCalledOnce()

    service.initializeEnvironmentData(second.strategy)
    await vi.advanceTimersByTimeAsync(0)
    expect(stop).toHaveBeenCalledOnce()
    expect(settled).toHaveBeenLastCalledWith(second.map, expect.any(Function))
    expect(second.source.setData).toHaveBeenCalled()
    expect(vi.getTimerCount()).toBe(1)
  })
})
