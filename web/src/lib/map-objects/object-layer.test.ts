import { describe, test, expect } from 'vitest'
import { OBJECT_MODELS } from './object-catalogue'
import { FAR_SUFFIX, shadowModel } from './object-models'
import { groundPlane, groundSampler, project, selectNearest } from './object-projection'
import { ObjectLayer } from './object-layer'
import { FS, OPAQUE_FS } from './object-shaders'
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

describe('selectNearest', () => {
  test('keeps the exact k smallest items without sorting the rest', () => {
    const items = [9, 1, 7, 3, 5, 2, 8, 4, 6, 0]
    selectNearest(items, 4, x => x)
    expect(items).toHaveLength(4)
    expect([...items].sort((a, b) => a - b)).toEqual([0, 1, 2, 3])
  })

  test('handles duplicates, zero limit, and limits >= length', () => {
    const dupes = [2, 2, 1, 2, 1, 3]
    selectNearest(dupes, 3, x => x)
    expect([...dupes].sort((a, b) => a - b)).toEqual([1, 1, 2])

    const empty = [1, 2, 3]
    selectNearest(empty, 0, x => x)
    expect(empty).toEqual([])

    const unchanged = [3, 1]
    selectNearest(unchanged, 5, x => x)
    expect(unchanged).toEqual([3, 1])
  })
})

describe('groundSampler', () => {
  test('steps down DEM zoom levels directly without calling queryTerrainElevation', () => {
    let queries = 0
    const map = {
      getTerrain: () => ({ source: 'dem' }),
      getZoom: () => 16.4,
      terrain: {
        tileManager: { maxzoom: 15 },
        getElevationForLngLatZoom: (at: { lng: number; lat: number }, z: number) =>
          z === 13 ? at.lng * 10 + at.lat : 0,
      },
      queryTerrainElevation: () => {
        queries++
        return 999
      },
    }
    const sample = groundSampler(map)!
    expect(sample(2, 5)).toBe(25)
    expect(queries).toBe(0)
  })

  test('returns null when terrain is off and falls back to queryTerrainElevation when no DEM accessor exists', () => {
    expect(groundSampler({ getTerrain: () => null })).toBeNull()
    const sample = groundSampler({
      getTerrain: () => ({ source: 'dem' }),
      queryTerrainElevation: ([lng, lat]: [number, number]) => lng + lat,
    })!
    expect(sample(3, 4)).toBe(7)
  })
})

describe('ObjectLayer shaders & arrange stability', () => {
  test('OPAQUE_FS omits discard and FS guards clumps behind v_leaf < 0.999', () => {
    expect(OPAQUE_FS).not.toContain('discard')
    expect(OPAQUE_FS).not.toContain('clumps(')
    expect(FS).toContain('if (v_leaf < 0.999)')
  })

  test('arrange keeps models intact and decouples shadowVersion from origin/LOD rebases', () => {
    const layer = new ObjectLayer([], {}, {}, { id: 'objects-test' }) as any
    let center = { lng: -73.985, lat: 40.758 }
    let zoom = 17.5
    layer.map = {
      getZoom: () => zoom,
      getCenter: () => center,
    }
    const stubModel = { cullable: true, width: 1, length: 1, primitives: [], flutters: false }
    layer.models.set('tree-a', stubModel)
    layer.models.set(`tree-a${FAR_SUFFIX}`, stubModel)
    layer.farModel.set('tree-a', `tree-a${FAR_SUFFIX}`)

    const p: any = {
      instance: { model: 'tree-a', height: 10, spread: 4, heading: 0, shade: 0.5 },
      x: 0,
      y: 0,
      z: 0,
      perMetre: 0,
      gx: 0,
      gy: 0,
    }
    project(-73.985, 40.758, 0, p)
    layer.placed = [p]

    layer.arrange()
    expect(layer.drawn).toEqual([{ model: 'tree-a', count: 1 }])
    const v1 = layer.shadowVersion
    const a1 = layer.arrangeVersion

    // Panning far enough to swap near -> far model must preserve models and NOT rebake shadows.
    center = { lng: -73.95, lat: 40.758 }
    zoom = 16.0
    layer.arrange()
    expect(layer.drawn).toEqual([{ model: `tree-a${FAR_SUFFIX}`, count: 1 }])
    expect(layer.shadowVersion).toBe(v1)
    expect(layer.arrangeVersion).toBe(a1 + 1)

    // Changing the placed object set MUST bump shadowVersion.
    const p2 = { ...p, instance: { ...p.instance, height: 14 }, x: p.x + 1e-4 }
    layer.placed = [p, p2]
    layer.arrange()
    expect(layer.shadowVersion).toBe(v1 + 1)
  })
})
