import { describe, it, expect } from 'vitest'
import { bookmarkFields } from './bookmark-fields'
import type { Place } from '@/types/place.types'

const place = {
  externalIds: { osm: 'node/1' },
  name: { value: 'Cafe' },
  address: { value: { formatted: '1 Main St' } },
  icon: { icon: 'coffee', iconPack: 'lucide', category: 'food' },
} as unknown as Place

describe('bookmarkFields', () => {
  it('records the place, its icon and where it is', () => {
    expect(
      bookmarkFields(place, { lat: 1, lng: 2 }, undefined, 'amber' as never),
    ).toEqual({
      externalIds: { osm: 'node/1' },
      name: 'Cafe',
      address: '1 Main St',
      lat: 1,
      lng: 2,
      icon: 'coffee',
      iconPack: 'lucide',
      iconColor: 'amber',
    })
  })

  it('prefers the name it was given and tolerates a bare place', () => {
    const bare = {
      externalIds: { osm: 'node/2' },
      name: { value: null },
    } as unknown as Place
    const fields = bookmarkFields(
      bare,
      { lat: 0, lng: 0 },
      'Mine',
      'amber' as never,
    )
    expect(fields.name).toBe('Mine')
    expect(
      bookmarkFields(bare, { lat: 0, lng: 0 }, undefined, 'amber' as never)
        .name,
    ).toBe('')
    expect(fields.address).toBeUndefined()
    expect(fields.icon).toBeUndefined()
  })
})
