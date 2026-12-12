import { describe, expect, test } from 'bun:test'
import { elevationProfile } from './elevation-profile'

const line = (n: number, height: (i: number) => number | undefined) =>
  Array.from({ length: n }, (_, i) => ({ lat: 35, lng: -80 + i * 0.0001, elevation: height(i) }))

describe('elevationProfile', () => {
  test('samples evenly from the first height to the last', () => {
    const profile = elevationProfile([{ mode: 'walking', geometry: line(11, i => 100 + i * 10) }])!
    expect(profile.distances[0]).toBe(0)
    expect(profile.distances).toHaveLength(11)
    expect(profile.elevations[0]).toBe(100)
    expect(profile.elevations.at(-1)).toBe(200)
    expect(profile.ascent).toBe(100)
    expect(profile.descent).toBe(0)
  })

  test('caps the samples', () => {
    const profile = elevationProfile([{ geometry: line(1000, i => i % 50) }], 200)!
    expect(profile.distances).toHaveLength(200)
    expect(profile.elevations).toHaveLength(200)
  })

  test('ignores wobble under 3 m when it works out the climb itself', () => {
    const heights = [100, 102, 100, 102, 100, 110, 108, 120]
    const profile = elevationProfile([{ geometry: line(heights.length, i => heights[i]) }])!
    expect(profile.ascent).toBe(20)
  })

  test('takes the router totals for walking and cycling, not driving', () => {
    const profile = elevationProfile([
      { mode: 'walking', geometry: line(5, () => 100), totalElevationGain: 40, totalElevationLoss: 12 },
      { mode: 'driving', geometry: line(5, () => 100), totalElevationGain: 300, totalElevationLoss: 300 },
    ])!
    expect(profile.ascent).toBe(40)
    expect(profile.descent).toBe(12)
  })

  test('keeps distance through stretches without heights', () => {
    const profile = elevationProfile([
      { mode: 'walking', geometry: line(3, () => 100) },
      { mode: 'transit', geometry: line(3, () => undefined).map(p => ({ ...p, lng: p.lng + 0.01 })) },
      { mode: 'walking', geometry: line(3, () => 120).map(p => ({ ...p, lng: p.lng + 0.02 })) },
    ])!
    expect(profile.distances.at(-1)).toBeGreaterThan(1800)
    expect(profile.elevations.at(-1)).toBe(120)
  })

  test('nothing to draw without two heights', () => {
    expect(elevationProfile([{ geometry: line(4, () => undefined) }])).toBeUndefined()
    expect(elevationProfile([])).toBeUndefined()
  })
})
