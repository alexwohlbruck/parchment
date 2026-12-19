import { describe, expect, it } from 'vitest'
import { authorSource } from './author-source'

describe('authorSource', () => {
  it('names the services Parchment shows content from', () => {
    expect(authorSource('parchment:sam@parchment.app')).toBe('Parchment')
    expect(authorSource('osm:4211')).toBe('OpenStreetMap')
    expect(authorSource('mangrove:Sam')).toBe('Mangrove')
  })

  it('capitalises any other review source', () => {
    expect(authorSource('foursquare:Kim')).toBe('Foursquare')
  })
})
