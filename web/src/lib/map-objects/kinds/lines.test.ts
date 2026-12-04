import { describe, test, expect } from 'vitest'
import { headingToBearing } from '@/lib/map-objects/kinds/furniture'
import { LONGEST_PIECE, lineInstance, placeLine } from './lines'
import { measure } from '@/lib/map-objects/tile-lines'

describe('lines', () => {
  const wire = { type: 'LineString', coordinates: [[-80.84, 35.2], [-80.838, 35.2], [-80.838, 35.202]] }

  test('a span runs along its segment', () => {
    const span = placeLine('wall', wire, null)[0]
    const wall = lineInstance('wall', '2.5', span)
    expect(wall.height).toBe(2.5)
    expect(wall.length).toBeCloseTo(span.length!, 6)
    // The model's x runs 90° clockwise of the way it faces.
    expect(headingToBearing(wall.heading)).toBeCloseTo((span.bearing + 90) % 360, 6)
  })

  test('each tile piece places only what is inside its own tile', () => {
    const east = { minLng: -80.839, maxLng: -80.83, minLat: 35, maxLat: 36 }
    const posts = placeLine('fence', wire, east).filter(p => p.model === 'fence-post')
    expect(posts).toHaveLength(2)
  })

  test('a long barrier is cut into pieces that fill its segment', () => {
    const pieces = placeLine('fence', wire, null).filter(p => p.model === 'fence-span' && p.seed === 0)
    const length = measure([-80.84, 35.2], [-80.838, 35.2]).length
    expect(pieces.length).toBe(Math.ceil(length / LONGEST_PIECE))
    for (const p of pieces) expect(p.length).toBeLessThanOrEqual(LONGEST_PIECE)
    expect(pieces.reduce((sum, p) => sum + p.length!, 0)).toBeCloseTo(length, 6)
  })

  test('masts stand along electrified track at an even spacing', () => {
    const track = { type: 'LineString', coordinates: [[-80.84, 35.2], [-80.83, 35.2]] }
    const masts = placeLine('catenary', track, null).filter(p => p.model === 'catenary-mast')
    const length = measure([-80.84, 35.2], [-80.83, 35.2]).length
    expect(masts.length).toBe(Math.floor((length - 27.5) / 55) + 1)
  })
})
