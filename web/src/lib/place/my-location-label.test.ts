import { describe, expect, it } from 'vitest'
import type { Place } from '@/types/place.types'
import { myLocationLabel } from './my-location-label'

const here = { lat: 35.227123, lng: -80.843129 }
const address = { value: { street1: '105 South Tryon Street', locality: 'Charlotte' }, sourceId: 'osm', timestamp: '' }

describe('myLocationLabel', () => {
  it('waits for a fix', () => {
    expect(myLocationLabel(null, null)).toBeNull()
  })

  it('names the place the user is inside', () => {
    const place = { id: 'osm/way/1', name: { value: 'Bank of America Plaza', sourceId: 'osm', timestamp: '' }, address } as Place
    expect(myLocationLabel(place, here)).toBe('Bank of America Plaza')
  })

  it('gives the street address outside any place, not the coordinates the server titles it with', () => {
    const place = { id: 'coords/35.2271/-80.8431', name: { value: '35.2271, -80.8431', sourceId: 'geocoding', timestamp: '' }, address } as Place
    expect(myLocationLabel(place, here)).toContain('105 South Tryon Street')
  })

  it('falls back to the coordinates', () => {
    expect(myLocationLabel(null, here)).toBe('35.22712, -80.84313')
  })
})
