import { describe, expect, test } from 'bun:test'
import { isDestinationPoint, isFixture, tagsOf, venueKind } from './venue-category'

type Tags = Record<string, string>

describe('venueKind', () => {
  test('knows airports and their terminals apart from other venues', () => {
    expect(venueKind({ aeroway: 'aerodrome' })).toBe('airport')
    expect(venueKind({ aeroway: 'terminal' })).toBe('terminal')
    for (const tags of <Tags[]>[{ shop: 'mall' }, { railway: 'station' }, { amenity: 'university' }, { leisure: 'stadium' }, { tourism: 'museum' }])
      expect(venueKind(tags)).toBe('venue')
  })

  test('does not count a terminal footbridge as a terminal', () => {
    expect(venueKind({ aeroway: 'terminal', building: 'bridge' })).toBeNull()
  })
})

describe('isDestinationPoint', () => {
  test('counts shops, food and drink, offices and clinics', () => {
    for (const tags of <Tags[]>[{ shop: 'clothes' }, { amenity: 'cafe' }, { office: 'company' }, { healthcare: 'dentist' }, { leisure: 'fitness_centre' }])
      expect(isDestinationPoint(tags)).toBe(true)
  })

  test('never counts fixtures, whatever brand they carry', () => {
    for (const tags of <Tags[]>[
      { amenity: 'atm', brand: 'Bank of America' },
      { amenity: 'vending_machine' },
      { amenity: 'toilets' },
      { amenity: 'charging_station' },
      { amenity: 'parking_entrance' },
      { aeroway: 'gate' },
      { tourism: 'information' },
      { shop: 'kiosk', vending: 'newspapers' },
    ]) {
      expect(isFixture(tags)).toBe(true)
      expect(isDestinationPoint(tags)).toBe(false)
    }
  })
})

describe('tagsOf', () => {
  test('falls back to the tag a preset stands for', () => {
    expect(tagsOf({ icon: { presetId: 'amenity/atm' } as any })).toEqual({ amenity: 'atm' })
    expect(tagsOf({ tags: { shop: 'mall' }, icon: { presetId: 'amenity/atm' } as any })).toEqual({ shop: 'mall' })
  })
})
