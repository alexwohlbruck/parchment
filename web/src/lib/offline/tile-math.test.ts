import { describe, expect, it } from 'vitest'
import type { Bounds } from '@/types/offline.types'
import { countTilesByZoom, isEnumerableTemplate, latToTileY, lngToTileX, sourceTileUrls, boundsWidthKm, tileUrl } from './tile-math'

const MIDTOWN: Bounds = [-74.0, 40.74, -73.96, 40.77]

describe('tile math', () => {
  it('finds the tile under a point', () => {
    expect(lngToTileX(-73.9855, 14)).toBe(4824)
    expect(latToTileY(40.758, 14)).toBe(6157)
  })

  it('counts every tile of every zoom in the bounds', () => {
    const source = { kind: 'vector' as const, tiles: ['https://t/{z}/{x}/{y}'], minzoom: 0, maxzoom: 2 }
    expect(countTilesByZoom(source, MIDTOWN)).toEqual([
      { z: 0, count: 1 },
      { z: 1, count: 1 },
      { z: 2, count: 1 },
    ])
    expect([...sourceTileUrls(source, MIDTOWN)]).toEqual([
      'https://t/0/0/0',
      'https://t/1/0/0',
      'https://t/2/1/1',
    ])
  })

  it('skips sources whose own bounds miss the region', () => {
    const source = {
      kind: 'vector' as const,
      tiles: ['https://t/{z}/{x}/{y}'],
      minzoom: 0,
      maxzoom: 14,
      bounds: [2, 48, 3, 49] as Bounds,
    }
    expect(countTilesByZoom(source, MIDTOWN)).toEqual([])
  })

  it('fills templates the way MapLibre picks among them', () => {
    expect(tileUrl(['https://a/{z}/{x}/{y}', 'https://b/{z}/{x}/{y}'], 3, 1, 2)).toBe('https://b/3/1/2')
    expect(tileUrl(['https://t/{z}/{x}/{-y}.png'], 2, 1, 0)).toBe('https://t/2/1/3.png')
  })

  it('only enumerates z/x/y templates', () => {
    expect(isEnumerableTemplate('https://t/{z}/{x}/{y}?v=1')).toBe(true)
    expect(isEnumerableTemplate('https://t/{quadkey}.png')).toBe(false)
    expect(isEnumerableTemplate('https://t/{bbox-epsg-3857}')).toBe(false)
  })

  it('measures the width of the bounds across their middle', () => {
    expect(boundsWidthKm([-74, 40, -73, 41])).toBeCloseTo(85, 0)
  })
})
