import { beforeEach, describe, expect, mock, test } from 'bun:test'
import type { Place } from '../../types/place.types'

let site: unknown = null

mock.module('./site-reader.service', () => ({ SITE_TOKENS: 0, readSite: async () => site }))
mock.module('../search/geocoding.service', () => ({
  forwardGeocode: async () => ({
    results: [
      {
        address: { value: { street1: '300 Camp Rd' } },
        geometry: { value: { center: { lat: 35.2468, lng: -80.8139 } } },
      } as Place,
    ],
  }),
  reverseGeocode: async () => ({ results: [] }),
}))
mock.module('../place/place-lookup.service', () => ({ lookupPlacesByNameAndLocation: async () => [] }))

const { findPlaceOnWeb } = await import('./web-place.service')

const near = { lat: 35.227, lng: -80.843 }
const website = 'https://www.instagram.com/jyuuni.clt'

describe('findPlaceOnWeb on a page it cannot read', () => {
  beforeEach(() => {
    site = null
  })

  test('says the page is walled off rather than that it lists no address', async () => {
    const lookup = await findPlaceOnWeb('Jyuuni, Charlotte', { near, website })
    expect(lookup).toEqual({
      status: 'not-found',
      reason: 'instagram.com only shows the page to signed-in visitors. Its street address would place it.',
    })
  })

  test('places the business at the address the user gave', async () => {
    const lookup = await findPlaceOnWeb('Jyuuni, Charlotte', { near, website, address: '300 Camp Road' })
    expect(lookup.status).toBe('found')
    if (lookup.status !== 'found') return
    expect(lookup.place.name.value).toBe('Jyuuni')
    expect(lookup.place.geometry.value.center).toEqual({ lat: 35.2468, lng: -80.8139 })
  })

  test('uses the given address when the page opens but names no business', async () => {
    site = { url: website, names: [] }
    const lookup = await findPlaceOnWeb('Jyuuni, Charlotte', { near, website, address: '300 Camp Road' })
    expect(lookup.status).toBe('found')
  })
})
