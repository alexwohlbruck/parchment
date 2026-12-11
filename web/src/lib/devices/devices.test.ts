import { describe, expect, test } from 'vitest'
import type { DeviceWire } from '@/types/devices.types'
import {
  deviceKindKey,
  deviceMarkers,
  isReportFresh,
  isDeviceFresh,
  isPrimaryQuiet,
  openDevice,
  sortDevices,
  DEVICE_FRESH_MS,
  PRIMARY_QUIET_MS,
  type DeviceView,
} from './devices'

const now = Date.parse('2026-12-10T12:00:00Z')

function wire(overrides: Partial<DeviceWire> = {}): DeviceWire {
  return {
    id: 'd1',
    platform: 'ios',
    formFactor: 'phone',
    appVersion: '1.0',
    osVersion: '18.0',
    encryptedInfo: 'sealed-info',
    encryptedLocation: 'sealed-location',
    locationNonce: '2026-12-10T11:59:00.000Z',
    locationUpdatedAt: '2026-12-10T11:59:00.000Z',
    isPrimary: false,
    lastSeenAt: '2026-12-10T11:59:00.000Z',
    isCurrent: false,
    ...overrides,
  }
}

const opener = {
  info: () => ({ name: 'Sam’s iPhone', model: 'iPhone 16 Pro' }),
  location: () => ({ lat: 40.7, lng: -74, timestamp: now }),
}

function view(overrides: Partial<DeviceView>): DeviceView {
  return { ...openDevice(wire(), opener), ...overrides }
}

describe('openDevice', () => {
  test('opens the sealed name and location', () => {
    const device = openDevice(wire(), opener)
    expect(device.info?.name).toBe('Sam’s iPhone')
    expect(device.location?.lat).toBe(40.7)
    expect(device.locationUpdatedAt?.toISOString()).toBe('2026-12-10T11:59:00.000Z')
  })

  test('a report sealed under another seed reads as no location, not an error', () => {
    const device = openDevice(wire(), {
      ...opener,
      location: () => {
        throw new Error('aes/gcm: invalid ghash tag')
      },
    })
    expect(device.location).toBeNull()
    expect(device.locationUpdatedAt).toBeNull()
    expect(device.info).not.toBeNull()
  })

  test('nothing sealed yet leaves both empty', () => {
    const device = openDevice(wire({ encryptedInfo: null, encryptedLocation: null }), opener)
    expect(device.info).toBeNull()
    expect(device.location).toBeNull()
  })
})

describe('sortDevices', () => {
  test('this device, then the primary, then the most recent', () => {
    const sorted = sortDevices([
      view({ id: 'old', lastSeenAt: new Date(now - 60_000) }),
      view({ id: 'primary', isPrimary: true, lastSeenAt: new Date(now - 3_600_000) }),
      view({ id: 'recent', lastSeenAt: new Date(now) }),
      view({ id: 'this', isCurrent: true, lastSeenAt: null }),
    ])
    expect(sorted.map((d) => d.id)).toEqual(['this', 'primary', 'recent', 'old'])
  })
})

describe('freshness', () => {
  test('a report is fresh for 10 min', () => {
    expect(isDeviceFresh(view({ locationUpdatedAt: new Date(now - DEVICE_FRESH_MS + 1) }), now)).toBe(true)
    expect(isDeviceFresh(view({ locationUpdatedAt: new Date(now - DEVICE_FRESH_MS) }), now)).toBe(false)
    expect(isDeviceFresh(view({ locationUpdatedAt: null }), now)).toBe(false)
  })

  test('a primary silent for a day is quiet', () => {
    expect(isPrimaryQuiet(view({ lastSeenAt: new Date(now - PRIMARY_QUIET_MS) }), now)).toBe(true)
    expect(isPrimaryQuiet(view({ lastSeenAt: new Date(now - 60_000) }), now)).toBe(false)
  })
})

describe('deviceKindKey', () => {
  test('names Apple devices by product and others by form', () => {
    expect(deviceKindKey({ platform: 'ios', formFactor: 'phone' })).toBe('iphone')
    expect(deviceKindKey({ platform: 'ios', formFactor: 'tablet' })).toBe('ipad')
    expect(deviceKindKey({ platform: 'android', formFactor: 'tablet' })).toBe('tablet')
  })
})

describe('deviceMarkers', () => {
  const devices = [
    view({ id: 'this', isCurrent: true }),
    view({ id: 'ipad', formFactor: 'tablet', locationUpdatedAt: new Date(now - DEVICE_FRESH_MS) }),
    view({ id: 'pixel', info: null }),
    view({ id: 'silent', location: null, locationUpdatedAt: null }),
  ]

  test('draws every other device with a location, never the one in hand', () => {
    const markers = deviceMarkers(devices, { showAll: true })
    expect(markers.map((m) => m.id)).toEqual(['ipad', 'pixel'])
  })

  test('a marker goes stale with its report, after 10 min', () => {
    const [ipad, pixel] = deviceMarkers(devices, { showAll: true })
    expect(isReportFresh(ipad.updatedAt, now)).toBe(false)
    expect(isReportFresh(pixel.updatedAt, now)).toBe(true)
  })

  test('leaves the name empty when the info will not open', () => {
    const pixel = deviceMarkers(devices, { showAll: true }).find((m) => m.id === 'pixel')
    expect(pixel?.name).toBeNull()
  })

  test('with the layer off, only the device whose page is open', () => {
    expect(deviceMarkers(devices, { showAll: false })).toEqual([])
    expect(deviceMarkers(devices, { showAll: false, openDeviceId: 'ipad' }).map((m) => m.id)).toEqual(['ipad'])
  })
})
