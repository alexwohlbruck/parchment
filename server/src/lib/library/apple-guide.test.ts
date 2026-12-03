import { describe, expect, test } from 'bun:test'
import { AppleGuideError, isAppleGuideHost, readGuidePage } from './apple-guide'

function cachedPlace(name: string, lat: number, lng: number, lines?: string[]) {
  return {
    mapsId: { shardedId: { center: { lat, lng } } },
    component: [
      { type: 'COMPONENT_TYPE_ENTITY', value: [{ entity: { name: [{ locale: 'en', stringValue: name }] } }] },
      ...(lines ? [{ type: 'COMPONENT_TYPE_ADDRESS_OBJECT', value: [{ addressObject: { formattedAddressLines: lines } }] }] : []),
    ],
  }
}

function page(initialState: unknown): string {
  return `<html><body><script id="shell-props" type="application/json">${JSON.stringify({ initialState })}</script></body></html>`
}

describe('readGuidePage', () => {
  test('reads the guide name and each place in guide order', () => {
    const html = page({
      cards: [{ opts: {} }, { opts: { collection: { name: ' Test guide ', places: [{ muid: '2' }, { muid: '1' }] } } }],
      placeCache: {
        '1': cachedPlace('Apollo Bagels', 40.716, -74.009, ['121 Reade St', 'New York, NY 10013', 'United States']),
        '2': cachedPlace('Pianoland', 40.609, -73.973),
      },
    })
    expect(readGuidePage(html)).toEqual({
      name: 'Test guide',
      places: [
        { muid: '2', name: 'Pianoland', lat: 40.609, lng: -73.973, address: null },
        { muid: '1', name: 'Apollo Bagels', lat: 40.716, lng: -74.009, address: '121 Reade St, New York, NY 10013, United States' },
      ],
    })
  })

  test('falls back to the map annotation for a place missing from the cache', () => {
    const html = page({
      cards: [{ opts: { collection: { name: 'Trip', places: [{ muid: '9' }] } } }],
      annotationsCache: { '9': { title: 'Coney Island', center: [40.575, -73.981] } },
    })
    expect(readGuidePage(html).places).toEqual([{ muid: '9', name: 'Coney Island', lat: 40.575, lng: -73.981, address: null }])
  })

  test('refuses a page without guide data', () => {
    expect(() => readGuidePage('<html>Not found</html>')).toThrow(AppleGuideError)
    expect(() => readGuidePage(page({ cards: [] }))).toThrow(AppleGuideError)
  })
})

describe('isAppleGuideHost', () => {
  test('only accepts Apple hosts over https', () => {
    expect(isAppleGuideHost(new URL('https://maps.apple/ug/x'))).toBe(true)
    expect(isAppleGuideHost(new URL('https://maps.apple.com.evil.com/'))).toBe(false)
    expect(isAppleGuideHost(new URL('http://maps.apple.com/guides'))).toBe(false)
  })
})
