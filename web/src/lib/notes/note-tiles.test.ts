import { describe, test, expect } from 'vitest'
import {
  parseBbox,
  bboxToString,
  getTilesForBbox,
  tileToBbox,
} from '@/lib/notes/note-tiles'

describe('parseBbox', () => {
  test('parses comma-separated bbox string', () => {
    const bbox = parseBbox('-74.1,40.0,-73.9,40.2')
    expect(bbox).toEqual({ west: -74.1, south: 40, east: -73.9, north: 40.2 })
  })
})

describe('bboxToString', () => {
  test('converts bbox object to string', () => {
    const str = bboxToString({ west: -74.1, south: 40, east: -73.9, north: 40.2 })
    expect(str).toBe('-74.1,40,-73.9,40.2')
  })
})

describe('getTilesForBbox', () => {
  test('lists every half-degree tile a bbox overlaps', () => {
    expect(
      getTilesForBbox({ west: -74.1, south: 40.1, east: -73.9, north: 40.6 }),
    ).toEqual(['-149:80', '-149:81', '-148:80', '-148:81'])
  })
})

describe('tileToBbox', () => {
  test('returns the bounds of a tile key', () => {
    expect(tileToBbox('-149:80')).toEqual({
      west: -74.5,
      south: 40,
      east: -74,
      north: 40.5,
    })
  })
})
