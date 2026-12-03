import { describe, expect, it } from 'vitest'
import { isBusiness, markClosed } from './lifecycle'

describe('markClosed', () => {
  it('keeps the premises and moves the business under disused:', () => {
    const tags = {
      amenity: 'restaurant',
      cuisine: 'american',
      name: "Tom's Coney Island",
      brand: 'Toms',
      'brand:wikidata': 'Q1',
      opening_hours: 'Mo-Su 07:00-22:00',
      phone: '+1 555 0100',
      website: 'https://example.com',
      building: 'retail',
      'building:levels': '1',
      'addr:housenumber': '12',
      'addr:street': 'Main Street',
      level: '0',
      wheelchair: 'yes',
    }
    expect(markClosed(tags, '2026-12-02')).toEqual({
      'disused:amenity': 'restaurant',
      old_name: "Tom's Coney Island",
      building: 'retail',
      'building:levels': '1',
      'addr:housenumber': '12',
      'addr:street': 'Main Street',
      level: '0',
      check_date: '2026-12-02',
    })
  })

  it('prefixes every business key the feature has', () => {
    const next = markClosed(
      { amenity: 'doctors', healthcare: 'doctor' },
      '2026-12-02',
    )
    expect(next['disused:amenity']).toBe('doctors')
    expect(next['disused:healthcare']).toBe('doctor')
    expect(next.amenity).toBeUndefined()
  })

  it('adds the name to existing old names without repeating it', () => {
    expect(
      markClosed({ shop: 'books', name: 'B', old_name: 'A' }, 'x').old_name,
    ).toBe('A;B')
    expect(
      markClosed({ shop: 'books', name: 'A', old_name: 'A' }, 'x').old_name,
    ).toBe('A')
  })

  it('leaves out old_name when the place had no name', () => {
    expect(markClosed({ shop: 'books' }, 'x')).not.toHaveProperty('old_name')
  })
})

describe('isBusiness', () => {
  it('is true for businesses and false for plain structures', () => {
    expect(isBusiness({ shop: 'bakery' })).toBe(true)
    expect(isBusiness({ building: 'yes' })).toBe(false)
    expect(isBusiness({ 'disused:shop': 'bakery' })).toBe(false)
  })
})
