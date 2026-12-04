import { describe, expect, it } from 'vitest'
import { standingSurface, surfaceHeight } from './landmark-surfaces'
import { LANDMARK_FLAVOR, ROLE, isStandable, landmarkFlavor, lngLatToModel, materialColor, materialRole, modelToLngLat } from './landmarks'

/** A square of `material` from (x0, z0) to (x1, z1) at height y, two triangles. */
function square(material: string, x0: number, z0: number, x1: number, z1: number, y: number | ((x: number, z: number) => number), node = -1) {
  const h = typeof y === 'number' ? () => y : y
  const corners = [[x0, z0], [x1, z0], [x1, z1], [x0, z1]]
  return {
    material,
    node,
    position: Float32Array.from(corners.flatMap(([x, z]) => [x, h(x, z), z])),
    index: Uint16Array.from([0, 2, 1, 0, 3, 2]),
  }
}

describe('landmark surface roles', () => {
  it('names the map-painted materials by prefix, casing before path', () => {
    expect(materialRole('foliage')).toBe(ROLE.foliage)
    expect(materialRole('foliage-shrubs')).toBe(ROLE.foliage)
    expect(materialRole('bark')).toBe(ROLE.bark)
    expect(materialRole('grass-lawn')).toBe(ROLE.grass)
    expect(materialRole('path')).toBe(ROLE.path)
    expect(materialRole('path-casing')).toBe(ROLE.pathCasing)
    expect(materialRole('pathway-stone')).toBe(ROLE.plain)
    expect(materialRole('grassland-mural')).toBe(ROLE.plain)
    expect(materialRole('window-2')).toBe(ROLE.window)
  })

  it('paints them in the flavor and leaves the rest alone', () => {
    const own: [number, number, number] = [0.1, 0.2, 0.3]
    const { surfaces } = LANDMARK_FLAVOR.light
    expect(materialColor('path', own, surfaces)).toEqual(surfaces.path)
    expect(materialColor('grass', own, surfaces)).toEqual(surfaces.grass)
    expect(materialColor('stone', own, surfaces)).toEqual(own)
    expect(LANDMARK_FLAVOR.dark.surfaces.path).not.toEqual(surfaces.path)
  })

  it('takes the object layer\'s shrubs and a seasonal grass', () => {
    const flavor = landmarkFlavor('light', undefined, { foliage: [0.9, 0.5, 0.1], shrub: [0.1, 0.5, 0.1], 'shrub-alt': [0.1, 0.4, 0.3], bark: [0.4, 0.3, 0.2] }, 'hsl(40, 40%, 60%)')
    expect(flavor.surfaces.foliage).toEqual([0.1, 0.5, 0.1])
    expect(flavor.surfaces.foliageAlt).toEqual([0.1, 0.4, 0.3])
    expect(flavor.surfaces.bark).toEqual([0.4, 0.3, 0.2])
    expect(flavor.surfaces.grass).not.toEqual(LANDMARK_FLAVOR.light.surfaces.grass)
  })

  it('lets objects stand on lawns and walkways only', () => {
    expect(isStandable('grass')).toBe(true)
    expect(isStandable('path')).toBe(true)
    // A casing's top is a parapet or a kerb, not somewhere to put a bench.
    expect(isStandable('path-casing')).toBe(false)
    expect(isStandable('foliage')).toBe(false)
    expect(isStandable('concrete')).toBe(false)
  })
})

describe('standingSurface', () => {
  it('is null for a model with nothing to stand on', () => {
    expect(standingSurface([square('concrete', 0, 0, 10, 10, 5)])).toBeNull()
  })

  it('finds the highest lawn over a point, and nothing beside it', () => {
    const surface = standingSurface([
      square('grass', -50, -50, 50, 50, (x) => 5 + x / 10),
      square('path', 0, 0, 10, 10, 20),
      // A roof over the lawn is not ground.
      square('roof', -40, -40, -30, -30, 30),
    ])!
    expect(surfaceHeight(surface, -20, 0)).toBeCloseTo(3, 4)
    expect(surfaceHeight(surface, 5, 5)).toBeCloseTo(20, 4)
    expect(surfaceHeight(surface, -35, -35)).toBeCloseTo(1.5, 4)
    // Just past the lawn's edge, the edge takes it; well past, nothing does.
    expect(surfaceHeight(surface, 53, 0)).toBeCloseTo(10, 1)
    expect(surfaceHeight(surface, 60, 0)).toBeNull()
  })

  it('leaves out walls and moving parts', () => {
    const wall = { material: 'grass', node: -1, position: Float32Array.from([0, 0, 0, 10, 0, 0, 10, 10, 0]), index: Uint16Array.from([0, 1, 2]) }
    expect(standingSurface([wall, square('grass', 0, 0, 10, 10, 3, 2)])).toBeNull()
  })

  it('is found from the map through the placement', () => {
    const landmark = { lng: -74.01, lat: 40.742, bearing: 28.6, scale: 1.5 }
    const [x, z] = lngLatToModel(landmark, ...modelToLngLat(landmark, 12, -7))
    expect(x).toBeCloseTo(12, 3)
    expect(z).toBeCloseTo(-7, 3)
  })
})
