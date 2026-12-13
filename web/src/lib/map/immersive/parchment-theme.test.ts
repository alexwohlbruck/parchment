import { describe, expect, it } from 'vitest'
import { ImmersiveMapSettings } from '@artembobkin/immersive-map'
import { applyParchmentLook, shadowTint, sunLightDirection } from './parchment-theme'
import { themeSky, themeTokens } from '@/lib/map-style/themes'
import { FALLBACK_CATEGORY_COLORS } from '@/lib/map-style/tokens'
import { cssColorToRgba } from './rgba'
import { globePalette } from '@/lib/map-style/globe-layers'

const look = (flavor: 'light' | 'dark') => ({
  tokens: themeTokens('charlotte', flavor),
  sky: themeSky('charlotte', flavor),
  categoryColors: FALLBACK_CATEGORY_COLORS[flavor],
  shadowColor: [0.33, 0.27, 0.25] as const,
  globe: globePalette(flavor),
})

describe('applyParchmentLook', () => {
  it('paints the engine theme in the map tokens', () => {
    const settings = ImmersiveMapSettings.default.edit(draft => applyParchmentLook(draft, look('light')))
    const theme = settings.data.mapStyle.theme
    const tokens = themeTokens('charlotte', 'light')
    expect(theme.layers.land).toEqual(cssColorToRgba(tokens.background_background_color))
    expect(theme.layers.roads.primary).toEqual(cssColorToRgba(tokens.road_major))
    expect(theme.features.buildingFillColor).toEqual(cssColorToRgba(tokens.building_3d_fill_extrusion_color))
    expect(theme.labels.poiCategories.food).toEqual(cssColorToRgba('#FF9933')!.slice(0, 3))
    expect(settings.data.scene.shadows.tint).toEqual(shadowTint([0.33, 0.27, 0.25]))
    expect(theme.labels.road.uppercased).toBe(false)
    expect(theme.globeLayers?.water[2]).toBeGreaterThan(theme.globeLayers!.water[0])
    expect(theme.layers.biomes.desert).toEqual(cssColorToRgba(globePalette('light').biome.desert))
  })

  it('follows the flavor', () => {
    const light = ImmersiveMapSettings.default.edit(draft => applyParchmentLook(draft, look('light')))
    const dark = ImmersiveMapSettings.default.night().edit(draft => applyParchmentLook(draft, look('dark')))
    expect(dark.data.mapStyle.theme.layers.land[0]).toBeLessThan(light.data.mapStyle.theme.layers.land[0])
  })
})

describe('shadowTint', () => {
  it('keeps the shadow colour\'s hue as a light multiplier', () => {
    const [r, g, b] = shadowTint([0.33, 0.27, 0.25])
    expect(r).toBe(1)
    expect(g).toBeLessThan(1)
    expect(b).toBeLessThan(g)
    expect(b).toBeGreaterThan(0.5)
  })
})

describe('sunLightDirection', () => {
  it('points toward the sun', () => {
    const [east, north, up] = sunLightDirection(Math.PI / 2, Math.PI / 4)
    expect(east).toBeCloseTo(Math.SQRT1_2, 9)
    expect(north).toBeCloseTo(0, 9)
    expect(up).toBeCloseTo(Math.SQRT1_2, 9)
  })

  it('keeps the sun above the horizon at night', () => {
    expect(sunLightDirection(0, -0.5)[2]).toBeGreaterThan(0)
  })
})
