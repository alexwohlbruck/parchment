import { describe, test, expect } from 'bun:test'
import { isNonceNewer } from './location-nonce'

describe('isNonceNewer', () => {
  test('only a strictly later time is newer', () => {
    expect(isNonceNewer('2026-01-02T03:04:05.001Z', '2026-01-02T03:04:05.000Z')).toBe(true)
    expect(isNonceNewer('2026-01-02T03:04:05.000Z', '2026-01-02T03:04:05.000Z')).toBe(false)
    expect(isNonceNewer('2026-01-02T03:04:04.000Z', '2026-01-02T03:04:05.000Z')).toBe(false)
  })

  test('compares instants, not offsets', () => {
    expect(isNonceNewer('2026-01-02T04:00:00.000+01:00', '2026-01-02T02:59:59.000Z')).toBe(true)
  })
})
