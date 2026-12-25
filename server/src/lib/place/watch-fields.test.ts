import { describe, expect, test } from 'bun:test'
import type { Place } from '../../types/place.types'
import { placeFields, watchPlaceFields } from './watch-fields'

const at = <T>(value: T) => ({ value, sourceId: 'osm' })

const cafe = {
  id: 'osm/node/1',
  externalIds: { osm: 'node/1' },
  name: at('Amélie’s'),
  description: at('A long description'),
  placeType: at('Cafe'),
  geometry: at({
    type: 'polygon' as const,
    center: { lat: 35.25, lng: -80.8 },
    rings: [[{ lat: 35.25, lng: -80.8 }, { lat: 35.26, lng: -80.81 }]],
  }),
  photos: [at({ url: 'https://images.test/1.jpg', sourceId: 'osm' })],
  address: at({ street1: '136 E 36th St', locality: 'Charlotte' }),
  contactInfo: {
    phone: at('+1 704 555 0100'),
    email: at('hello@cafe.test'),
    website: at('https://cafe.test'),
    socials: { instagram: at('cafe') },
  },
  openingHours: at({ regularHours: [{ day: 1, open: '07:00', close: '21:00' }], isOpen24_7: false, isPermanentlyClosed: false, isTemporarilyClosed: false }),
  amenities: { wifi: at(true) },
  ratings: { rating: at(0.9), reviewCount: at(120) },
  reviews: [at({ id: 'r1', text: 'Lovely' })],
  tags: { amenity: 'cafe' },
  widgets: [],
  icon: { category: 'food_and_drink', icon: 'cafe', iconPack: 'maki' as const },
  timezone: 'America/New_York',
  sources: [{ id: 'osm', name: 'OpenStreetMap' }],
  lastUpdated: '2026-12-01T00:00:00.000Z',
  createdAt: '2026-12-01T00:00:00.000Z',
} as unknown as Place

describe('watchPlaceFields', () => {
  const watch = watchPlaceFields(cafe)

  test('keeps what the watch place page shows', () => {
    expect(watch.name.value).toBe('Amélie’s')
    expect(watch.placeType.value).toBe('Cafe')
    expect(watch.address?.value.street1).toBe('136 E 36th St')
    expect(watch.contactInfo.phone?.value).toBe('+1 704 555 0100')
    expect(watch.openingHours?.value.regularHours).toHaveLength(1)
    expect(watch.ratings?.reviewCount.value).toBe(120)
    expect(watch.timezone).toBe('America/New_York')
    expect(watch.icon?.icon).toBe('cafe')
  })

  test('reduces the geometry to its centre', () => {
    expect(watch.geometry.value).toEqual({ type: 'polygon', center: { lat: 35.25, lng: -80.8 } })
  })

  test('drops photos, reviews, amenities, tags and other contacts', () => {
    expect(watch.photos).toEqual([])
    expect(watch.amenities).toEqual({})
    expect(watch.description).toBeNull()
    expect(watch.contactInfo).toEqual({ phone: cafe.contactInfo.phone, email: null, website: null, socials: {} })
    expect('reviews' in watch).toBe(false)
    expect('tags' in watch).toBe(false)
    expect('widgets' in watch).toBe(false)
  })

  test('leaves the place whole without a field set', () => {
    expect(placeFields(cafe, undefined)).toBe(cafe)
    expect(placeFields(cafe, 'watch')).toEqual(watch)
  })
})
