import { describe, test, expect } from 'vitest'
import { bearingOf, headingToBearing, furnitureInstance } from './furniture'
import { load } from '@/test/fixtures/map-objects/models'

describe('street furniture', () => {
  const at = (props: Record<string, unknown>) =>
    furnitureInstance({ properties: { id: 'node/1', ...props } }, -73.97, 40.76)

  test('reads a bearing in degrees or as a compass point', () => {
    expect(bearingOf('')).toBeNull()
    expect(bearingOf('forward')).toBeNull()
    expect(bearingOf('E')).toEqual(bearingOf('90'))
    expect(bearingOf('NW')).toEqual(bearingOf('315'))
  })

  /**
   * The one that matters, and the one that was wrong: a bench tagged 130° has
   * to end up facing 130°. The first version negated the bearing, which faces
   * it at `180 - bearing` — right at 90°, wrong everywhere else, and 43°
   * instead of 130° for the bench that caught it.
   */
  test.each([0, 45, 90, 130, 180, 270, 315])('a bench tagged %i faces %i', degrees => {
    expect(headingToBearing(bearingOf(String(degrees))!)).toBeCloseTo(degrees % 360, 6)
  })

  test('every compass point round-trips to its own bearing', () => {
    for (const [point, degrees] of Object.entries({ N: 0, NE: 45, E: 90, SE: 135, S: 180, SW: 225, W: 270, NW: 315 })) {
      expect(headingToBearing(bearingOf(point)!), point).toBeCloseTo(degrees, 6)
    }
  })

  test.each(['bench', 'picnic_table', 'billboard'])('a %s without a direction is skipped', kind => {
    expect(at({ kind })).toBeNull()
    expect(at({ kind, direction: '180' })).not.toBeNull()
  })

  test('bins take a hashed angle, since a drum has no front', () => {
    const bin = at({ kind: 'waste_basket' })!
    expect(bin.model).toBe('waste-basket')
    expect(bin.heading).toBeGreaterThanOrEqual(0)
  })

  test('a fountain in a pond is a jet, not a basin', () => {
    expect(at({ kind: 'fountain_jet' })!.model).toBe('fountain-jet')
    expect(at({ kind: 'fountain' })!.model).toBe('fountain')
  })

  test('waste disposal shares the recycling model', () => {
    expect(at({ kind: 'waste_disposal' })!.model).toBe('recycling')
    expect(at({ kind: 'recycling' })!.model).toBe('recycling')
  })

  test('a bench mapped without a back has none', () => {
    const back = (backrest?: string) => at({ kind: 'bench', direction: '180', backrest })!.model
    expect([back(), back('yes'), back('no')]).toEqual(['bench', 'bench', 'bench-backless'])
  })

  test('an amenity with no model is skipped rather than guessed at', () => {
    expect(at({ kind: 'vending_machine' })).toBeNull()
  })

  test('furniture is drawn at its real size', () => {
    const bench = at({ kind: 'bench', direction: 'N' })!
    let [low, high] = [Infinity, -Infinity]
    for (const p of load('bench').primitives)
      for (let i = 0; i < p.position.length; i += 3) {
        low = Math.min(low, p.position[i])
        high = Math.max(high, p.position[i])
      }
    expect((high - low) * bench.spread).toBeCloseTo(1.8, 1)
    expect(bench.height).toBeCloseTo(0.84, 2)
  })
})
