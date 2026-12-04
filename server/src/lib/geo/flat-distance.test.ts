import { describe, expect, test } from 'bun:test'
import { boundsAround, flatMeters } from './flat-distance'

describe('flatMeters', () => {
  test('measures a degree of latitude', () => {
    expect(flatMeters({ lat: 40, lng: -74 }, { lat: 41, lng: -74 })).toBeCloseTo(111_320, 5)
  })

  test('shrinks longitude by the cosine of the mid latitude', () => {
    const d = flatMeters({ lat: 60, lng: 0 }, { lat: 60, lng: 1 })
    expect(d).toBeCloseTo(111_320 * Math.cos((60 * Math.PI) / 180), 5)
  })
})

describe('boundsAround', () => {
  test('pads the centre by the radius in each direction', () => {
    const b = boundsAround({ lat: 0, lng: 10 }, 111_320)
    expect(b.north).toBeCloseTo(1, 10)
    expect(b.south).toBeCloseTo(-1, 10)
    expect(b.east).toBeCloseTo(11, 10)
    expect(b.west).toBeCloseTo(9, 10)
  })

  test('widens the longitude span away from the equator', () => {
    const b = boundsAround({ lat: 60, lng: 0 }, 1000)
    expect(b.east - b.west).toBeCloseTo((2 * 1000) / (111_320 * 0.5), 6)
  })
})
