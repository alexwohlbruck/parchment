import { describe, expect, it } from 'vitest'
import { offlineCacheKey } from './offline-cache-key'

describe('offlineCacheKey', () => {
  it('drops the session token and keeps everything else', () => {
    expect(offlineCacheKey('https://api.test/proxy/barrelman/basemap/1/2/3?v=1&token=abc')).toBe(
      'https://api.test/proxy/barrelman/basemap/1/2/3?v=1',
    )
  })
})
