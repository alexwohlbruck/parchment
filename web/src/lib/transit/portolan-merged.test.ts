import { describe, expect, it } from 'vitest'
import {
  featureFeed,
  mergedTileTemplate,
  parseMergedTileJSON,
  perFeedRegions,
} from './portolan-merged'

const region = (feed: string) => ({ feed, maxzoom: 15 })

describe('perFeedRegions', () => {
  const regions = [region('mta-subway'), region('amtrak'), region('lirr')]

  it('keeps every feed when there are no merged tiers', () => {
    expect(perFeedRegions(regions, [])).toBe(regions)
  })

  it('leaves out the feeds any tier draws', () => {
    const left = perFeedRegions([...regions, region('odd')], [{ feeds: ['mta-subway', 'lirr'] }, { feeds: ['amtrak'] }])
    expect(left.map(r => r.feed)).toEqual(['odd'])
  })
})

describe('featureFeed', () => {
  it('prefers the feature’s own feed tag', () => {
    expect(featureFeed({ _feed: 'lirr' }, '_local')).toBe('lirr')
  })

  it('falls back to the pyramid it came from', () => {
    expect(featureFeed({ route: '2' }, 'mta-subway')).toBe('mta-subway')
    expect(featureFeed({ _feed: '' }, 'mta-subway')).toBe('mta-subway')
    expect(featureFeed(null, 'amtrak')).toBe('amtrak')
  })
})

describe('mergedTileTemplate', () => {
  it('busts caches by version', () => {
    expect(mergedTileTemplate('https://api/proxy/portolan', '_local', 'a b')).toBe(
      'https://api/proxy/portolan/_local/{z}/{x}/{y}.mvt?v=a%20b',
    )
    expect(mergedTileTemplate('https://api/proxy/portolan', '_intercity')).toBe(
      'https://api/proxy/portolan/_intercity/{z}/{x}/{y}.mvt',
    )
  })
})

describe('parseMergedTileJSON', () => {
  it('reads the fields the map is built from', () => {
    expect(
      parseMergedTileJSON({ tilejson: '3.0.0', minzoom: 0, maxzoom: 18, bounds: [1, 2, 3, 4], feeds: ['a'], version: 'x' }),
    ).toEqual({ feeds: ['a'], minzoom: 0, maxzoom: 18, bounds: [1, 2, 3, 4], version: 'x' })
  })

  it('treats a manifest with no feeds as no merged pyramid', () => {
    expect(parseMergedTileJSON({ maxzoom: 18, feeds: [] })).toBeNull()
    expect(parseMergedTileJSON({ maxzoom: 18 })).toBeNull()
    expect(parseMergedTileJSON(null)).toBeNull()
  })
})
