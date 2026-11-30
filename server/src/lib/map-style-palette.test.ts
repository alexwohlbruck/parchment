import { describe, expect, test } from 'bun:test'
import { parsePalette } from './map-style-palette'
import { MAP_STYLE_COLOR_GROUPS, type MapStyleColors, type MapStylePalette } from '../types/map-style.types'

const colors = (hex: string) =>
  Object.fromEntries(
    Object.entries(MAP_STYLE_COLOR_GROUPS).map(([group, keys]) => [group, Object.fromEntries(keys.map(k => [k, hex]))]),
  ) as MapStyleColors

const palette: MapStylePalette = { light: colors('#f0e8d8'), dark: colors('#1a2230'), font: 'Inter', uppercaseRoadLabels: false }

describe('parsePalette', () => {
  test('accepts a complete palette', () => {
    expect(parsePalette(palette)).toEqual(palette)
  })

  test('drops fields the schema does not name', () => {
    const extra = { ...palette, mood: 'cosy', light: { ...palette.light, land: { ...palette.light.land, lava: '#ff0000' } } }
    expect(parsePalette(extra)).toEqual(palette)
  })

  test('refuses a missing colour', () => {
    const { ground: _, ...land } = palette.light.land
    expect(parsePalette({ ...palette, light: { ...palette.light, land } })).toBeNull()
  })

  test('refuses colours that are not six-digit hex', () => {
    const land = { ...palette.dark.land, water: 'hsl(200, 50%, 40%)' }
    expect(parsePalette({ ...palette, dark: { ...palette.dark, land } })).toBeNull()
  })

  test('refuses a font it cannot draw', () => {
    expect(parsePalette({ ...palette, font: 'Comic Sans' })).toBeNull()
  })
})
