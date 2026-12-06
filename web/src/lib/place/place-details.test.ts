import { describe, expect, it } from 'vitest'
import { getWifiStatus } from './place-details'
import enUS from '@/lib/i18n/en-US.json'
import esES from '@/lib/i18n/es-ES.json'

const labelKey = (tags: Record<string, string>) => getWifiStatus(tags)?.labelKey

describe('getWifiStatus', () => {
  it('is null without internet access', () => {
    expect(getWifiStatus({})).toBeNull()
    expect(getWifiStatus({ internet_access: 'no' })).toBeNull()
  })

  it('names the access by who can use it and what it costs', () => {
    expect(labelKey({ internet_access: 'wlan' })).toBe('place.details.wifi.available')
    expect(labelKey({ internet_access: 'free' })).toBe('place.details.wifi.free')
    expect(labelKey({ internet_access: 'wlan', 'internet_access:fee': 'no' })).toBe('place.details.wifi.free')
    expect(labelKey({ internet_access: 'customers' })).toBe('place.details.wifi.customers')
    expect(labelKey({ internet_access: 'wlan', 'internet_access:fee': 'yes' })).toBe('place.details.wifi.paid')
  })

  it('passes the network and password through', () => {
    expect(getWifiStatus({
      internet_access: 'wlan',
      'internet_access:ssid': 'Cafe',
      'internet_access:password': 'beans',
    })).toMatchObject({ ssid: 'Cafe', password: 'beans' })
  })

  it('has a label in every locale for each kind', () => {
    for (const locale of [enUS, esES]) {
      expect(Object.keys(locale.place.details.wifi).sort()).toEqual(['available', 'customers', 'free', 'paid'])
    }
  })
})
