import { beforeEach, describe, expect, mock, test } from 'bun:test'
import type { Place } from '../../types/place.types'

let site: unknown = null
let press: unknown = null

mock.module('./site-reader.service', () => ({ SITE_TOKENS: 0, readSite: async () => site, readPress: async () => press }))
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
    press = null
  })

  test('says the page is walled off rather than that it lists no address', async () => {
    const lookup = await findPlaceOnWeb('Jyuuni, Charlotte', { near, website })
    expect(lookup).toEqual({
      status: 'not-found',
      reason: 'instagram.com only shows the page to signed-in visitors, and no article about it gives a street address.',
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

  test('takes the address from an article about it, crediting the article', async () => {
    press = {
      business: { name: 'Jyuuni', types: [], preset: 'amenity/cafe', address: { street: '300 Camp Rd', locality: 'Charlotte' } },
      url: 'https://www.qcitymetro.com/we-tried-it/jyuuni',
    }
    const lookup = await findPlaceOnWeb('Jyuuni, Charlotte', { near, website: 'https://www.instagram.com/jyuuni.clt' })
    expect(lookup.status).toBe('found')
    if (lookup.status !== 'found') return
    expect(lookup.place.geometry.value.center).toEqual({ lat: 35.2468, lng: -80.8139 })
    expect(lookup.place.unmapped?.presetId).toBe('amenity/cafe')
    expect(lookup.corroboratedBy).toEqual(['qcitymetro.com'])
  })

  test('shows the business it read even when nothing gives its address', async () => {
    site = {
      url: 'https://dreamyoga.example/',
      names: ['Dream Yoga'],
      business: { name: 'Dream Yoga', types: [], preset: 'leisure/fitness_centre/yoga' },
    }
    const lookup = await findPlaceOnWeb('Dream Yoga, Indian Land', { near, website: 'https://dreamyoga.example/' })
    expect(lookup.status).toBe('unplaced')
    if (lookup.status !== 'unplaced') return
    expect(lookup.place.name.value).toBe('Dream Yoga')
    expect(lookup.place.geometry).toBeUndefined()
    expect(lookup.place.contactInfo.website?.value).toBe('https://dreamyoga.example/')
  })

  test('places a business only listings know at the address the user gave', async () => {
    const lookup = await findPlaceOnWeb('Dream Yoga, Indian Land', {
      near,
      website: 'https://www.yelp.com/biz/dream-yoga-indian-land',
      address: '300 Camp Road',
    })
    expect(lookup.status).toBe('found')
    if (lookup.status !== 'found') return
    expect(lookup.place.tags?.website).toBeUndefined()
  })
})
