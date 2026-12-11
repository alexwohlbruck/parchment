import { describe, expect, it } from 'vitest'
import { sessionDevice, sessionDeviceLabel } from './session-device'

const label = (userAgent: string | null) => sessionDeviceLabel(sessionDevice({ userAgent }))

describe('sessionDevice', () => {
  it('labels the iOS app', () => {
    expect(label('Parchment/1.4.0 (iOS 26.1; iPhone17,1)')).toBe('iOS · Parchment')
  })

  it('labels the Android app', () => {
    expect(label('Parchment/1.4.0 (Android 16; Pixel 9 Pro)')).toBe('Android · Parchment')
  })

  it('labels a browser by its OS and name', () => {
    expect(
      label('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36'),
    ).toBe('Mac OS · Chrome')
    expect(
      label('Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1'),
    ).toBe('iOS · Mobile Safari')
  })

  it("doesn't treat another app's Parchment token as ours", () => {
    expect(sessionDevice({ userAgent: 'Parchment/1.0 (Windows NT 10.0)' }).browser).not.toBe('Parchment')
  })

  it('is empty without a user agent', () => {
    expect(label(null)).toBe('')
  })

  it('reads a watch from the session, not its user agent', () => {
    const watch = sessionDevice({ userAgent: 'Parchment/1.4.0 (watchOS; Watch7,5)', platform: 'watchos', model: 'Watch7,5' })
    expect(watch).toEqual({ watch: 'watchos', model: 'Watch7,5', browser: 'Parchment' })
    expect(sessionDeviceLabel({ ...watch, os: 'Apple Watch' })).toBe('Apple Watch · Watch7,5')
    expect(sessionDevice({ userAgent: 'Parchment/1.4.0 (watchOS; Watch7,5)', platform: null }).watch).toBeUndefined()
  })
})
