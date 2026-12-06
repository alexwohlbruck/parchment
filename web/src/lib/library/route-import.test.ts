import { describe, expect, test } from 'vitest'
import type { FeatureCollection, Position } from 'geojson'
import { simplifyTrack, trackFromCollection, trackWaypoints } from './route-import'

/** A zig-zag, so every point carries some shape. */
const zigzag = (n: number): Position[] =>
  Array.from({ length: n }, (_, i) => [i * 0.001, i % 2 ? 0.0005 : 0, 100 + i])

describe('trackFromCollection', () => {
  test('joins a multi-part line and takes its name', () => {
    const collection: FeatureCollection = {
      type: 'FeatureCollection',
      features: [
        { type: 'Feature', properties: { name: 'Summit' }, geometry: { type: 'Point', coordinates: [5, 5] } },
        {
          type: 'Feature',
          properties: { name: ' Loop ' },
          geometry: { type: 'MultiLineString', coordinates: [[[0, 0], [1, 0]], [[1, 0], [2, 0]]] },
        },
      ],
    }
    expect(trackFromCollection(collection, 'file')).toEqual({
      name: 'Loop',
      positions: [[0, 0], [1, 0], [2, 0]],
    })
  })

  test('null when the file only has points', () => {
    const collection: FeatureCollection = {
      type: 'FeatureCollection',
      features: [{ type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: [0, 0] } }],
    }
    expect(trackFromCollection(collection, 'file')).toBeNull()
  })
})

describe('simplifyTrack', () => {
  test('fits the limit and keeps both ends', () => {
    const track = zigzag(500)
    const kept = simplifyTrack(track, 40)
    expect(kept.length).toBeLessThanOrEqual(40)
    expect(kept.length).toBeGreaterThan(2)
    expect(kept[0]).toEqual([0, 0])
    expect(kept.at(-1)).toEqual([0.499, 0.0005])
  })

  test('a track already under the limit is untouched', () => {
    expect(simplifyTrack(zigzag(10), 40)).toHaveLength(10)
  })
})

describe('trackWaypoints', () => {
  const track = { name: 'x', positions: zigzag(5) }

  test('keeping the track draws every leg straight', () => {
    const wps = trackWaypoints(track, false)
    expect(wps[0].pathMode).toBeUndefined()
    expect(wps.slice(1).every(w => w.pathMode === 'straight')).toBe(true)
  })

  test('following roads leaves legs to the router', () => {
    expect(trackWaypoints(track, true).every(w => !w.pathMode)).toBe(true)
  })
})
