import { describe, it, expect } from 'vitest'
import { boundsAround, boundsContain, boundsOfPoints } from './map-bounds'

describe('boundsOfPoints', () => {
  it('boxes every point', () => {
    expect(
      boundsOfPoints([
        { lat: 35, lng: -80 },
        { lat: 36, lng: -81 },
        { lat: 35.5, lng: -79 },
      ]),
    ).toEqual({ minLat: 35, minLng: -81, maxLat: 36, maxLng: -79 })
  })

  it('ignores points without coordinates', () => {
    expect(
      boundsOfPoints([{ lat: 35, lng: -80 }, { lat: NaN, lng: 0 }]),
    ).toEqual({ minLat: 35, minLng: -80, maxLat: 35, maxLng: -80 })
  })

  it('returns null for nothing to box', () => {
    expect(boundsOfPoints([])).toBeNull()
  })
})

describe('boundsAround', () => {
  it('reaches the radius each way, wider in longitude away from the equator', () => {
    const atEquator = boundsAround({ lat: 0, lng: 10 }, 5)
    expect(atEquator.north).toBeCloseTo(5 / 111)
    expect(atEquator.south).toBeCloseTo(-5 / 111)
    expect(atEquator.east - 10).toBeCloseTo(5 / 111)

    const at60 = boundsAround({ lat: 60, lng: 10 }, 5)
    expect(at60.east - 10).toBeCloseTo((5 / 111) * 2)
    expect(at60.north - 60).toBeCloseTo(5 / 111)
  })
})

describe('boundsContain', () => {
  const bounds = { north: 2, south: 0, east: 2, west: 0 }
  it('includes the edges and excludes what is outside', () => {
    expect(boundsContain(bounds, { lat: 1, lng: 1 })).toBe(true)
    expect(boundsContain(bounds, { lat: 2, lng: 0 })).toBe(true)
    expect(boundsContain(bounds, { lat: 2.1, lng: 1 })).toBe(false)
    expect(boundsContain(bounds, { lat: 1, lng: -0.1 })).toBe(false)
  })
})
