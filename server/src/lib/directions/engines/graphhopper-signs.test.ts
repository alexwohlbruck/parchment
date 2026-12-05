import { describe, expect, test } from 'bun:test'
import { graphHopperManeuver } from './graphhopper-signs'

describe('graphHopperManeuver', () => {
  test.each([
    [-3, { type: 'turn', modifier: 'sharp-left' }],
    [2, { type: 'turn', modifier: 'right' }],
    [-7, { type: 'continue', modifier: 'slight-left' }],
    [0, { type: 'continue', modifier: 'straight' }],
    [-98, { type: 'turn', modifier: 'u-turn' }],
    [6, { type: 'roundabout' }],
    [-6, { type: 'roundabout' }],
    [4, { type: 'destination' }],
    [5, { type: 'destination' }],
  ] as const)('sign %i', (sign, maneuver) => {
    expect(graphHopperManeuver(sign)).toEqual(maneuver)
  })

  test('tells a keep from a slight turn by type', () => {
    expect(graphHopperManeuver(7).type).toBe('continue')
    expect(graphHopperManeuver(1).type).toBe('turn')
  })

  test('carries on through a sign it does not know', () => {
    expect(graphHopperManeuver(42)).toEqual({ type: 'continue' })
  })
})
