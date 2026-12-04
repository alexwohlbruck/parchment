import { describe, expect, test } from 'vitest'
import { bearingDeg, distanceMeters, lerpLatLng, projectLatLng } from './geodesy'

describe('lerpLatLng', () => {
  const a = { lat: 0, lng: 0 }
  const b = { lat: 10, lng: 20 }

  test('t=0 returns a', () => {
    expect(lerpLatLng(a, b, 0)).toEqual(a)
  })

  test('t=1 returns b', () => {
    expect(lerpLatLng(a, b, 1)).toEqual(b)
  })

  test('t=0.5 returns midpoint', () => {
    const mid = lerpLatLng(a, b, 0.5)
    expect(mid.lat).toBeCloseTo(5, 6)
    expect(mid.lng).toBeCloseTo(10, 6)
  })

  test('clamps t outside [0,1]', () => {
    expect(lerpLatLng(a, b, -1)).toEqual(a)
    expect(lerpLatLng(a, b, 2)).toEqual(b)
  })
})

describe('projectLatLng', () => {
  test('east heading projects ~the right distance', () => {
    // 1 m/s east for 1000s → ~1km east. Equator, so cos(lat)=1.
    const out = projectLatLng({ lat: 0, lng: 0 }, 1, 90, 1000)
    expect(out.lat).toBeCloseTo(0, 6)
    // 1 km east at the equator is ~0.00898 degrees longitude.
    expect(out.lng).toBeCloseTo(0.00898, 4)
  })

  test('north heading projects to higher lat', () => {
    const out = projectLatLng({ lat: 35, lng: -80 }, 1, 0, 1000)
    expect(out.lat).toBeGreaterThan(35)
    expect(out.lng).toBeCloseTo(-80, 6)
  })

  test('zero distance is a no-op', () => {
    const origin = { lat: 35.21, lng: -80.82 }
    const out = projectLatLng(origin, 0, 90, 1000)
    expect(out.lat).toBeCloseTo(origin.lat, 9)
    expect(out.lng).toBeCloseTo(origin.lng, 9)
  })
})

describe('bearingDeg', () => {
  const origin = { lat: 35, lng: -80 }
  test('east is ~90°', () => {
    expect(bearingDeg(origin, { lat: 35, lng: -79.99 })).toBeCloseTo(90, 0)
  })
  test('north is ~0°', () => {
    expect(bearingDeg(origin, { lat: 35.01, lng: -80 })).toBeCloseTo(0, 0)
  })
  test('south is ~180°', () => {
    expect(bearingDeg(origin, { lat: 34.99, lng: -80 })).toBeCloseTo(180, 0)
  })
  test('west is ~270°', () => {
    expect(bearingDeg(origin, { lat: 35, lng: -80.01 })).toBeCloseTo(270, 0)
  })
  test('result always in [0, 360)', () => {
    for (let i = 0; i < 360; i += 17) {
      const target = projectLatLng(origin, 1, i, 100)
      const b = bearingDeg(origin, target)
      expect(b).toBeGreaterThanOrEqual(0)
      expect(b).toBeLessThan(360)
    }
  })
})

describe('distanceMeters', () => {
  test('zero between identical points', () => {
    const p = { lat: 35.21, lng: -80.82 }
    expect(distanceMeters(p, p)).toBeCloseTo(0, 6)
  })

  test('symmetric', () => {
    const a = { lat: 0, lng: 0 }
    const b = { lat: 0, lng: 0.01 }
    expect(distanceMeters(a, b)).toBeCloseTo(distanceMeters(b, a), 6)
  })

  test('round-trip with projectLatLng', () => {
    // project east 100m, the distance back should be ~100m.
    const origin = { lat: 35.21, lng: -80.82 }
    const projected = projectLatLng(origin, 1, 90, 100) // 100m east
    expect(distanceMeters(origin, projected)).toBeCloseTo(100, 0)
  })
})
