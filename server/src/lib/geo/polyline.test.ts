import { describe, test, expect } from 'bun:test'
import { decodePolyline } from './polyline'

describe('decodePolyline', () => {
  test('decodes the reference polyline at precision 5', () => {
    const points = decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@', 5)
    expect(points).toHaveLength(3)
    expect(points[0].lat).toBeCloseTo(38.5, 5)
    expect(points[0].lng).toBeCloseTo(-120.2, 5)
    expect(points[2].lat).toBeCloseTo(43.252, 5)
    expect(points[2].lng).toBeCloseTo(-126.453, 5)
  })

  test('defaults to precision 6', () => {
    const [point] = decodePolyline('_p~iF~ps|U')
    expect(point.lat).toBeCloseTo(3.85, 5)
    expect(point.lng).toBeCloseTo(-12.02, 5)
  })

  test('is empty for an empty string', () => {
    expect(decodePolyline('')).toEqual([])
  })
})
