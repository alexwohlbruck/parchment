import { afterEach, describe, expect, it } from 'vitest'
import { MAP_STYLE_IDS } from '@/types/map.types'
import type { MapStylePalette } from '@/types/map-style.types'
import {
  contrast,
  illegibleLabels,
  legiblePalette,
  paletteFromStyle,
  themeFromPalette,
  withLegibleLabels,
} from './style-palette'
import { setCustomThemes, themeTokens, themeTypography } from './themes'

const HEX = /^#[0-9a-f]{6}$/

const allColors = (palette: MapStylePalette) =>
  (['light', 'dark'] as const).flatMap(f => Object.values(palette[f]).flatMap(group => Object.values(group)))

afterEach(() => setCustomThemes({}))

describe('paletteFromStyle', () => {
  it.each(MAP_STYLE_IDS)('reads every colour of %s as hex', style => {
    const colors = allColors(paletteFromStyle(style))
    expect(colors.length).toBeGreaterThan(70)
    for (const color of colors) expect(color).toMatch(HEX)
  })

  it('keeps the font and road label casing', () => {
    expect(paletteFromStyle('chart').font).toBe('EB Garamond')
    expect(paletteFromStyle('cupertino').uppercaseRoadLabels).toBe(true)
    expect(paletteFromStyle('charlotte')).toMatchObject({ font: 'Geist', uppercaseRoadLabels: false })
  })
})

describe('themeFromPalette', () => {
  const palette: MapStylePalette = { ...paletteFromStyle('mountain-view'), font: 'Roboto', uppercaseRoadLabels: true }

  it('reads back as the palette it was made from', () => {
    setCustomThemes({ 'custom:a': themeFromPalette(palette) })
    expect(paletteFromStyle('custom:a')).toEqual(palette)
  })

  it('paints the map with the palette over the default tokens', () => {
    const water = '#123456'
    const custom = { ...palette, dark: { ...palette.dark, land: { ...palette.dark.land, water } } }
    setCustomThemes({ 'custom:a': themeFromPalette(custom) })
    const tokens = themeTokens('custom:a', 'dark')
    expect(tokens.water_fill_color).toBe(water)
    expect(tokens.river_line_color).toBe(water)
    expect(tokens.glacier_fill_color).toBe(themeTokens('charlotte', 'dark').glacier_fill_color)
  })

  it('draws labels in Geist unless asked otherwise', () => {
    setCustomThemes({ 'custom:a': themeFromPalette({ ...palette, font: 'Geist', uppercaseRoadLabels: false }) })
    expect(themeTypography('custom:a')).toBeUndefined()
  })

  it('falls back to Charlotte once a style is gone', () => {
    setCustomThemes({ 'custom:a': themeFromPalette(palette) })
    setCustomThemes({})
    expect(themeTokens('custom:a', 'light')).toEqual(themeTokens('charlotte', 'light'))
  })
})

describe('legible labels', () => {
  const base = paletteFromStyle('charlotte')

  it('leaves the built-in styles alone', () => {
    for (const style of MAP_STYLE_IDS) {
      const palette = paletteFromStyle(style)
      expect(illegibleLabels(palette.light)).toEqual([])
      expect(legiblePalette(palette)).toEqual(palette)
    }
  })

  it('darkens a label lost on a pale ground', () => {
    const light = { ...base.light, labels: { ...base.light.labels, strong: '#e8e4dc' } }
    expect(illegibleLabels(light)).toEqual(['strong'])
    const fixed = withLegibleLabels(light)
    expect(contrast(fixed.labels.strong, light.land.ground)).toBeGreaterThanOrEqual(4.5)
    expect(illegibleLabels(fixed)).toEqual([])
  })

  it('lightens a label lost on dark water', () => {
    const dark = { ...base.dark, labels: { ...base.dark.labels, water: base.dark.land.water } }
    const fixed = withLegibleLabels(dark)
    expect(contrast(fixed.labels.water, dark.land.water)).toBeGreaterThanOrEqual(3)
  })
})
