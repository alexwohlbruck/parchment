import { describe, test, expect, vi } from 'vitest'

const apiGet = vi.hoisted(() => vi.fn())
vi.mock('@/lib/api', () => ({
  api: { get: apiGet, post: vi.fn(), put: vi.fn() },
}))

import { fetchKmVersion } from './identity.service'

describe('fetchKmVersion', () => {
  test('reads the current key version', async () => {
    apiGet.mockResolvedValueOnce({ data: { kmVersion: 3 } })
    expect(await fetchKmVersion()).toBe(3)
    expect(apiGet).toHaveBeenCalledWith('/users/me/km-version')
  })
})
