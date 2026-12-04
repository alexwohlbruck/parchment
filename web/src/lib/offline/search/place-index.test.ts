import { describe, expect, it } from 'vitest'
import { buildPlaceIndex, searchPlaceIndex } from './place-index'

describe('place index', () => {
  const place = (id: string, name: string, lng = 0) => ({ id, name, category: 'amenity/cafe', lng, lat: 0 })
  const index = buildPlaceIndex([
    place('node/1', 'Joe Coffee', 0.05),
    place('node/2', 'Joe Coffee', 0),
    place('node/3', 'Coffee Joe'),
    { ...place('way/4', 'Broadway', 0), category: 'highway/primary' },
    { ...place('way/5', 'Broadway', 0.001), category: 'highway/primary' },
  ])

  it('ranks the exact name first and the nearer of two equal names above the farther', () => {
    const hits = searchPlaceIndex(index, 'joe coff', { near: { lat: 0, lng: 0 } })
    expect(hits.map(h => h.place.id)).toEqual(['node/2', 'node/1', 'node/3'])
  })

  it('keeps one stretch of a street per neighbourhood', () => {
    expect(searchPlaceIndex(index, 'broadway').map(h => h.place.id)).toEqual(['way/4'])
  })
})
