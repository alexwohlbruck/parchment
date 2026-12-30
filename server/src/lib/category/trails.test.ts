import { describe, expect, test } from 'bun:test'
import { trailSummary, withTrailSummaries } from './trails'

const point = { value: { type: 'point' as const, center: { lat: 35, lng: -80 } } }

describe('trailSummary', () => {
  test('measures a mapped line', () => {
    const geometry = { value: { type: 'linestring' as const, center: { lat: 35, lng: -80 }, nodes: [{ lat: 35, lng: -80 }, { lat: 35.01, lng: -80 }] } }
    expect(trailSummary({ geometry, tags: { ascent: '120' } } as any)).toEqual({ length: 1112, ascent: 120 })
  })

  test('falls back to the route distance tag, in kilometres unless it says otherwise', () => {
    expect(trailSummary({ geometry: point, tags: { distance: '12.8' } } as any)).toEqual({ length: 12800, ascent: null })
    expect(trailSummary({ geometry: point, tags: { distance: '3 mi', ascent: '500 ft' } } as any)).toEqual({ length: 4828, ascent: 152 })
  })

  test('a trailhead with neither has no summary', () => {
    expect(trailSummary({ geometry: point, tags: { highway: 'trailhead' } } as any)).toBeNull()
    expect(trailSummary({ geometry: point, tags: { distance: 'long' } } as any)).toBeNull()
  })

  test('adds the summary only where there is one', () => {
    const [route, head] = withTrailSummaries([
      { geometry: point, tags: { distance: '2' } },
      { geometry: point, tags: {} },
    ] as any[])
    expect(route.trail).toEqual({ value: { length: 2000, ascent: null } })
    expect(head.trail).toBeUndefined()
  })
})
