import { describe, expect, it, vi } from 'vitest'
import type { StyleSpecification } from 'maplibre-gl'
import { MAP_STYLE_IDS, ShadowMode } from '@/types/map.types'
import { TILT_FADE_PITCH } from '@/lib/map/lighting/shadow-mode'
import { categoryPalette } from '@server/lib/category/category-palette'
import { LANDMARK_SURFACE_SAMPLES, landmarksFile, placeholderUrl, poiBadgeColorsFile, shadingFile, shadowModesFile, spriteKey, styleVariants, withPlaceholders } from './style-export'
import { poiBadgeColors } from './tokens'
import { MIDSUMMER } from '@/lib/map-objects/seasons'
import { seasonalLandmarkFlavor } from '@/lib/map-objects/landmarks/landmark-flavor'

const TILES = 'https://tiles.example'

describe('styleVariants', () => {
  const variants = styleVariants()
  const of = (basemap: string) => variants.filter(v => v.basemap === basemap)

  it('covers every style, flavor, POI style and road setting once on standard', () => {
    expect(of('standard')).toHaveLength(MAP_STYLE_IDS.length * 2 * 2 * 2)
    expect(variants).toContainEqual({ key: 'charlotte-dark-glyph-sd', basemap: 'standard', mapStyle: 'charlotte', flavor: 'dark', poiStyle: 'glyph', hdRoads: false })
  })

  it('draws hybrid in the dark flavor, once per POI style and road setting', () => {
    expect(of('hybrid')).toHaveLength(MAP_STYLE_IDS.length * 2 * 2)
    expect(variants).toContainEqual({ key: 'chart-hybrid-badge-hd', basemap: 'hybrid', mapStyle: 'chart', flavor: 'dark', poiStyle: 'badge', hdRoads: true })
    expect(spriteKey(of('hybrid')[0])).toBe(`${of('hybrid')[0].mapStyle}-dark`)
  })

  it('has one aerial per style', () => {
    expect(of('satellite').map(v => v.key)).toEqual(MAP_STYLE_IDS.map(id => `${id}-aerial`))
  })

  it('never repeats a key', () => {
    expect(new Set(variants.map(v => v.key)).size).toBe(variants.length)
  })
})

describe('placeholderUrl', () => {
  it('swaps the tile server and the web origin', () => {
    expect(placeholderUrl(`${TILES}/basemap/{z}/{x}/{y}?v=1`, TILES)).toBe('{{tiles}}/basemap/{z}/{x}/{y}?v=1')
    expect(placeholderUrl('/fonts/{fontstack}/{range}.pbf', TILES)).toBe('{{assets}}/fonts/{fontstack}/{range}.pbf')
    expect(placeholderUrl('https://elsewhere.example/a.png', TILES)).toBe('https://elsewhere.example/a.png')
  })

  it('refuses a URL it cannot place', () => {
    expect(() => placeholderUrl('custom://tile', TILES)).toThrow()
  })
})

describe('withPlaceholders', () => {
  const style = {
    version: 8,
    glyphs: '/fonts/{fontstack}/{range}.pbf',
    sprite: '/sprites/parchment',
    sources: {
      basemap: { type: 'vector', tiles: [`${TILES}/basemap/{z}/{x}/{y}?v=1`], maxzoom: 14 },
      globe: { type: 'vector', tiles: ['globe://{z}/{x}/{y}'], maxzoom: 5, attribution: 'Natural Earth' },
      relief: { type: 'raster', tiles: ['/globe/v2/relief/{z}/{x}/{y}.webp'], tileSize: 256 },
      pins: { type: 'geojson', data: { type: 'FeatureCollection', features: [] } },
    },
    layers: [{ id: 'bg', type: 'background' }],
  } as StyleSpecification

  const out = withPlaceholders(style, { tileServerUrl: TILES, sprite: 'sprite-chart-dark.abc', globeFile: 'globe.def.pmtiles' })

  it('points glyphs and sprite at the assets origin, the sprite at the baked sheet', () => {
    expect(out.glyphs).toBe('{{assets}}/fonts/{fontstack}/{range}.pbf')
    expect(out.sprite).toBe('{{assets}}/styles/v1/sprite-chart-dark.abc')
  })

  it('rewrites tile sources and reads the globe from the packed archive', () => {
    expect(out.sources.basemap).toEqual({ type: 'vector', tiles: ['{{tiles}}/basemap/{z}/{x}/{y}?v=1'], maxzoom: 14 })
    expect(out.sources.globe).toEqual({ type: 'vector', url: 'pmtiles://{{assets}}/styles/v1/globe.def.pmtiles', maxzoom: 5, attribution: 'Natural Earth' })
    expect(out.sources.relief).toMatchObject({ tiles: ['{{assets}}/globe/v2/relief/{z}/{x}/{y}.webp'] })
    expect(out.sources.pins).toEqual(style.sources.pins)
    expect(out.layers).toBe(style.layers)
  })
})

describe('poiBadgeColorsFile', () => {
  const file = poiBadgeColorsFile(categoryPalette)

  it('has every category in both flavors', () => {
    for (const flavor of ['light', 'dark'] as const) {
      expect(Object.keys(file[flavor])).toEqual(categoryPalette.map(c => c.id))
    }
  })

  it('matches what the web paints with the palette the server serves', () => {
    const colors = Object.fromEntries(categoryPalette.map(c => [c.id, c.colors.dark]))
    expect(file.dark.food_and_drink).toEqual(poiBadgeColors('food_and_drink', 'dark', colors))
    expect(file.light.park.plate).not.toBe(file.dark.park.plate)
  })
})

describe('shadingFile', () => {
  const file = shadingFile()

  it('holds every flavor with each map style, plain enough for JSON', () => {
    for (const flavor of ['light', 'dark'] as const) {
      expect(Object.keys(file[flavor].themes)).toEqual([...MAP_STYLE_IDS])
      expect(JSON.parse(JSON.stringify(file[flavor]))).toEqual(file[flavor])
    }
  })

  it('keeps the edge width in CSS pixels, whatever the screen', () => {
    vi.stubGlobal('devicePixelRatio', 3)
    expect(shadingFile().light.options.edgeWidth).toBe(file.light.options.edgeWidth)
    vi.unstubAllGlobals()
  })

  it('lights only the dark flavor at night', () => {
    expect(file.light.options.facades.night).toBe(0)
    expect(file.dark.options.facades.night).toBe(1)
    expect(file.light.options.lightIntensity).toBe(0)
    expect(file.dark.options.lightIntensity).toBeGreaterThan(0)
  })
})

describe('shadowModesFile', () => {
  it('maps each mode to the engine visibility', () => {
    expect(shadowModesFile()).toEqual({
      [ShadowMode.OFF]: { visibility: 0 },
      [ShadowMode.TILTED]: { visibilityPitchRamp: [...TILT_FADE_PITCH] },
      [ShadowMode.ALWAYS]: {},
    })
  })
})

describe('landmarksFile', () => {
  const file = landmarksFile()

  it('gives every style and flavor 18 surface floats, held and through the year', () => {
    for (const style of MAP_STYLE_IDS) for (const flavor of ['light', 'dark'] as const) {
      const { held, seasonal } = file.surfaces[style][flavor]
      expect(held).toHaveLength(18)
      expect(seasonal).toHaveLength(LANDMARK_SURFACE_SAMPLES)
      for (const sample of seasonal) expect(sample).toHaveLength(18)
    }
  })

  it('orders the floats as the engine reads them, from the web flavor', () => {
    const { surfaces } = seasonalLandmarkFlavor('dark', 'cupertino', false, MIDSUMMER)
    const held = file.surfaces.cupertino.dark.held
    expect(held.slice(0, 3)).toEqual(surfaces.foliage.map(c => Math.round(c * 1e4) / 1e4))
    expect(held.slice(9, 12)).toEqual(surfaces.grass.map(c => Math.round(c * 1e4) / 1e4))
    expect(held.slice(15, 18)).toEqual(surfaces.pathCasing.map(c => Math.round(c * 1e4) / 1e4))
  })

  it('turns the lawns with the year when seasonal', () => {
    const { seasonal } = file.surfaces.charlotte.light
    expect(seasonal[0].slice(9, 12)).not.toEqual(seasonal[12].slice(9, 12))
  })
})
