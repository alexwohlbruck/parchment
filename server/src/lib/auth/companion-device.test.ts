import { describe, expect, test } from 'bun:test'
import { companionDevice, companionUserAgent } from './companion-device'

describe('companion user agent', () => {
  test('round-trips an Apple Watch with its app version', () => {
    const agent = companionUserAgent({ platform: 'watchos', model: 'Watch7,5', appVersion: '1.4.0' })
    expect(agent).toBe('Parchment/1.4.0 (watchOS; Watch7,5)')
    expect(companionDevice(agent)).toEqual({ platform: 'watchos', model: 'Watch7,5' })
  })

  test('round-trips a Wear OS watch whose model has spaces and no app version', () => {
    const agent = companionUserAgent({ platform: 'wearos', model: 'Pixel Watch 3' })
    expect(agent).toBe('Parchment (Wear OS; Pixel Watch 3)')
    expect(companionDevice(agent)).toEqual({ platform: 'wearos', model: 'Pixel Watch 3' })
  })

  test("doesn't read a phone or browser agent as a watch", () => {
    expect(companionDevice('Parchment/1.4.0 (iOS 26.1; iPhone17,1)')).toBeNull()
    expect(companionDevice('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)')).toBeNull()
    expect(companionDevice(null)).toBeNull()
  })
})
