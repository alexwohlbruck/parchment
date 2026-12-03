import { describe, test, expect } from 'vitest'
import { OBJECT_MODELS } from './object-catalogue'
import { FAR_SUFFIX, shadowModel } from './object-models'
import { groundPlane, project } from './object-projection'
import { MercatorCoordinate } from 'maplibre-gl'

describe('projection', () => {
  const places: Array<[string, number, number, number]> = [
    ['null island', 0, 0, 0],
    ['Charlotte', -80.8394, 35.216, 0],
    ['Manhattan', -73.9903, 40.734, 12],
    ['Quito', -78.4678, -0.1807, 2850],
    ['Tromso', 18.9553, 69.6492, 40],
    ['Wellington', 174.7762, -41.2865, 5],
    ['dateline', 179.9, -8.5, 0],
  ]

  test.each(places)('%s matches MercatorCoordinate', (_name, lng, lat, elevation) => {
    const out = { instance: null as any, x: 0, y: 0, z: 0, perMetre: 0 }
    project(lng, lat, elevation, out)
    const reference = MercatorCoordinate.fromLngLat([lng, lat], elevation)
    expect(out.x).toBeCloseTo(reference.x, 12)
    expect(out.y).toBeCloseTo(reference.y, 12)
    expect(out.z).toBeCloseTo(reference.z, 12)
    expect(out.perMetre).toBeCloseTo(reference.meterInMercatorCoordinateUnits(), 12)
  })
})

describe('ground plane', () => {
  const slope = (east: number, south: number) => 40 + 0.3 * east - 0.1 * south

  test('recovers a planar slope from any heading when sampled both ways', () => {
    for (const heading of [0, 0.7, 2, -2.5]) {
      const plane = groundPlane(heading, 20, 4, slope)
      expect(plane.elevation).toBeCloseTo(40, 9)
      expect(plane.gx).toBeCloseTo(0.3, 9)
      expect(plane.gy).toBeCloseTo(-0.1, 9)
    }
  })

  test('sampled along only, it keeps the rise along the object and ignores the cross slope', () => {
    const plane = groundPlane(0, 20, 0, slope)
    expect(plane.gx).toBeCloseTo(0.3, 9)
    expect(plane.gy).toBe(0)
  })

  test('meets the ground at both ends however the ground curves between them', () => {
    const hill = (east: number, south: number) => 100 - 0.01 * (east * east + south * south) + 0.2 * east
    const heading = 0.4
    const along = 60
    const plane = groundPlane(heading, along, 0, hill)
    for (const sign of [-1, 1]) {
      const east = sign * Math.cos(heading) * (along / 2)
      const south = sign * Math.sin(heading) * (along / 2)
      expect(plane.elevation + plane.gx * east + plane.gy * south).toBeCloseTo(hill(east, south), 9)
    }
  })

  test('flat ground has no slope', () => {
    expect(groundPlane(1, 30, 5, () => 12)).toEqual({ elevation: 12, gx: 0, gy: 0 })
  })
})

describe('object shadows', () => {
  const models = new Set(Object.keys(OBJECT_MODELS))
  test('cast with the far variant where the manifest has one', () => {
    expect(shadowModel({ model: 'tree-broadleaf-a', stretched: false }, models)).toBe(`tree-broadleaf-a${FAR_SUFFIX}`)
    expect(shadowModel({ model: `tree-broadleaf-a${FAR_SUFFIX}`, stretched: false }, models)).toBe(`tree-broadleaf-a${FAR_SUFFIX}`)
  })

  test('a stretched batch keeps its own model, whose length sets its scale', () => {
    expect(shadowModel({ model: 'tree-broadleaf-a', stretched: true }, models)).toBe('tree-broadleaf-a')
  })
})
