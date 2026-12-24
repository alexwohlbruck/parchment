import { describe, expect, test } from 'bun:test'
import { containingPlaces, isContainingPlace } from './containing-area'

describe('isContainingPlace', () => {
  test('keeps the areas around ARVACI Coffee in Brooklyn', () => {
    const kept: Record<string, string>[] = [
      { boundary: 'administrative', admin_level: '7', name: 'Brooklyn', border_type: 'borough' },
      { boundary: 'administrative', admin_level: '6', place: 'county', name: 'Kings County' },
      { boundary: 'administrative', admin_level: '5', name: 'New York' },
      { place: 'island', name: 'Long Island', type: 'multipolygon' },
      { boundary: 'region', place: 'region', name: 'Downstate New York' },
      { boundary: 'administrative', admin_level: '4', name: 'New York' },
      { place: 'neighbourhood', name: 'Crown Heights' },
      { leisure: 'park', name: 'Prospect Park' },
      { boundary: 'protected_area', leisure: 'nature_reserve', name: 'Jamaica Bay Wildlife Refuge' },
      { boundary: 'national_park', name: 'Gateway National Recreation Area' },
    ]
    expect(kept.filter(isContainingPlace)).toEqual(kept)
  })

  test('drops time zones, postcodes and statistical areas', () => {
    expect(isContainingPlace({ boundary: 'timezone', name: 'America/New_York', timezone: 'America/New_York', type: 'boundary' })).toBe(false)
    expect(isContainingPlace({ boundary: 'statistical', name: 'New York metropolitan area', type: 'boundary' })).toBe(false)
    expect(isContainingPlace({ boundary: 'postal_code', postal_code: '11216', type: 'boundary' })).toBe(false)
    expect(isContainingPlace({ boundary: 'political', political_division: 'congressional_district', name: "New York's 9th congressional district" })).toBe(false)
    expect(isContainingPlace({ boundary: 'census', name: 'Census Tract 315' })).toBe(false)
    expect(isContainingPlace({ boundary: 'maritime', name: 'United States 12 NM' })).toBe(false)
  })
})

describe('containingPlaces', () => {
  const tagsOf = (area: Record<string, string>) => area
  const communityBoard = { boundary: 'administrative', admin_level: '10', name: 'Manhattan Community Board 3' }
  const manhattan = { boundary: 'administrative', admin_level: '7', border_type: 'borough', name: 'Manhattan' }

  test('drops a community board around a mapped neighbourhood', () => {
    const lowerEastSide = { boundary: 'place', type: 'boundary', name: 'Lower East Side' }
    expect(containingPlaces([lowerEastSide, communityBoard, manhattan], tagsOf)).toEqual([lowerEastSide, manhattan])
  })

  test('keeps a bare admin_level 10 where it is the only neighbourhood', () => {
    const banksville = { boundary: 'administrative', admin_level: '10', name: 'Banksville' }
    const pittsburgh = { boundary: 'administrative', admin_level: '8', border_type: 'city', name: 'Pittsburgh' }
    expect(containingPlaces([banksville, pittsburgh], tagsOf)).toEqual([banksville, pittsburgh])
  })

  test('still drops system boundaries', () => {
    const tz = { boundary: 'timezone', name: 'America/New_York' }
    expect(containingPlaces([manhattan, tz], tagsOf)).toEqual([manhattan])
  })
})
