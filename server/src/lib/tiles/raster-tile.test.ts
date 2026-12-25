import { describe, expect, test } from 'bun:test'
import { negotiateRasterFormat, parseRasterTile, rasterAttribution, rasterCredits, rasterTilePath } from './raster-tile'

const params = { version: 'a1b2c3d4e5f6', variant: 'watch-dark', scale: '2', z: '15', x: '9650', file: '12318.webp' }

describe('parseRasterTile', () => {
  test('reads a tile', () => {
    expect(parseRasterTile(params)).toEqual({ version: 'a1b2c3d4e5f6', variant: 'watch-dark', scale: 2, z: 15, x: 9650, y: 12318, format: 'webp' })
    expect(parseRasterTile({ ...params, file: '12318.png' })?.format).toBe('png')
  })

  test.each([
    ['scale', { scale: '3' }],
    ['zoom past 18', { z: '19' }],
    ['x off the map', { z: '2', x: '4', file: '0.webp' }],
    ['y off the map', { z: '2', x: '0', file: '4.webp' }],
    ['format', { file: '12318.jpg' }],
    ['variant', { variant: 'Watch_Dark' }],
    ['version', { version: '../etc' }],
    ['negative', { x: '-1' }],
  ])('rejects a bad %s', (_, change) => {
    expect(parseRasterTile({ ...params, ...change })).toBeNull()
  })
})

describe('negotiateRasterFormat', () => {
  test('serves WebP to clients that read it', () => {
    expect(negotiateRasterFormat('webp', 'image/webp,image/png')).toBe('webp')
    expect(negotiateRasterFormat('webp', '*/*')).toBe('webp')
    expect(negotiateRasterFormat('webp', undefined)).toBe('webp')
  })

  test('falls back to PNG when Accept lacks WebP, or when the path asks for it', () => {
    expect(negotiateRasterFormat('webp', 'image/png')).toBe('png')
    expect(negotiateRasterFormat('png', 'image/webp')).toBe('png')
  })
})

test('rasterTilePath', () => {
  expect(rasterTilePath({ version: 'v2', variant: 'watch-light', scale: 1, z: 3, x: 1, y: 2 }, 'png')).toBe('/tiles/raster/v2/watch-light/1/3/1/2.png')
})

describe('rasterCredits', () => {
  test('credits the terrain only when the outdoors variants are offered', () => {
    expect(rasterCredits(['watch-light'])).toEqual(['© OpenStreetMap contributors', '© MapTiler'])
    expect(rasterCredits(['watch-light', 'outdoors-dark'])).toEqual(['© OpenStreetMap contributors', '© MapTiler', '© Mapterhorn'])
  })
})

describe('rasterAttribution', () => {
  test('credits Mapterhorn only when the topographic map is offered', () => {
    expect(rasterAttribution(['watch-light', 'watch-dark'])).toBe('© OpenStreetMap contributors')
    expect(rasterAttribution(['watch-light', 'outdoors-light-ft'])).toBe('© OpenStreetMap contributors, © Mapterhorn')
  })
})
