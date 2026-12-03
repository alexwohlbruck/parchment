import { describe, test, expect } from 'vitest'
import { objectPalette } from './object-palette'

describe('flavors', () => {
  const light = objectPalette('light')
  const dark = objectPalette('dark')

  test('both flavors colour every role', () => {
    expect(Object.keys(dark).sort()).toEqual(Object.keys(light).sort())
  })

  /** An object has to belong to the ground it stands on. */
  test('night objects are darker than day ones, role for role', () => {
    for (const role of Object.keys(light)) {
      const sum = (c: [number, number, number]) => c[0] + c[1] + c[2]
      expect(sum(dark[role]), role).toBeLessThan(sum(light[role]))
    }
  })
})
