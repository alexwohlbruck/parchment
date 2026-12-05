import { describe, expect, it } from 'vitest'
import type { StyleSpecification } from 'maplibre-gl'
import { MAP_STYLE_IDS } from '@/types/map.types'
import { placeholderUrl, styleVariants, withPlaceholders } from './style-export'

const TILES = 'https://tiles.example'

describe('styleVariants', () => {
  it('covers every style, flavor, POI style and road setting once', () => {
    const variants = styleVariants()
    expect(variants).toHaveLength(MAP_STYLE_IDS.length * 2 * 2 * 2)
    expect(new Set(variants.map(v => v.key)).size).toBe(variants.length)
    expect(variants).toContainEqual({ key: 'charlotte-dark-glyph-sd', mapStyle: 'charlotte', flavor: 'dark', poiStyle: 'glyph', hdRoads: false })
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
