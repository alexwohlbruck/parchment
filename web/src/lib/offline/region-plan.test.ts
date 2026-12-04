import { describe, expect, it } from 'vitest'
import type { Bounds } from '@/types/offline.types'
import { planRegion, regionUrls, scaledTileBytes } from './region-plan'

const MIDTOWN: Bounds = [-74.0, 40.74, -73.96, 40.77]

describe('planRegion', () => {
  const source = (id: string, bounds?: Bounds) => ({
    kind: 'vector' as const,
    tiles: [`https://t/${id}/{z}/{x}/{y}`],
    minzoom: 0,
    maxzoom: 2,
    ...(bounds ? { bounds } : {}),
    files: [`https://t/${id}/style.json`],
  })

  it('keeps only sources that reach the region, once each', () => {
    const plan = planRegion(MIDTOWN, [
      { id: 'a', name: 'A', sources: [source('nyc'), source('paris', [2, 48, 3, 49])], files: ['https://t/index.json'] },
      { id: 'b', name: 'B', sources: [source('nyc')], files: ['https://t/index.json'] },
    ])
    expect(plan.sources.map(s => s.tiles[0])).toEqual(['https://t/nyc/{z}/{x}/{y}'])
    expect(plan.files).toEqual(['https://t/index.json', 'https://t/nyc/style.json'])
    expect(plan.total).toBe(5)
    expect(plan.optionBytes.b).toBe(0)
    expect(plan.optionBytes.a).toBe(plan.estimatedBytes)
    expect([...regionUrls({ bounds: MIDTOWN, ...plan })]).toHaveLength(5)
  })
})

describe('scaledTileBytes', () => {
  it('grows a deep sample toward lower zooms, within what a tile can hold', () => {
    expect(scaledTileBytes(40_000, 16, 16)).toBe(20_000)
    expect(scaledTileBytes(40_000, 16, 14)).toBe(80_000)
    expect(scaledTileBytes(40_000, 16, 9)).toBe(500_000)
    expect(scaledTileBytes(0, 16, 16)).toBe(2_000)
  })
})
