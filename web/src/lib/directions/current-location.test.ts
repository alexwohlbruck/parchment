import { describe, expect, it } from 'vitest'
import { hasUsableFix } from './current-location'

describe('hasUsableFix', () => {
  it('accepts a real position', () => {
    expect(hasUsableFix({ latitude: 40.7, longitude: -74 })).toBe(true)
  })

  it('rejects the placeholder before the first fix', () => {
    expect(hasUsableFix({ latitude: Infinity, longitude: Infinity })).toBe(false)
    expect(hasUsableFix({ latitude: null, longitude: null })).toBe(false)
  })

  it('rejects a zero coordinate, as the callers always have', () => {
    expect(hasUsableFix({ latitude: 0, longitude: 10 })).toBe(false)
  })
})
