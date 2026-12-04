import { describe, it, expect } from 'vitest'
import * as turf from '@turf/turf'
import type { Position } from 'geojson'
import { smoothStroke, constrainPosition } from './annotation-geometry'

describe('constrainPosition', () => {
  it('squares a rectangle off its baseline', () => {
    const positions: Position[] = [
      [0, 0],
      [0.01, 0],
    ]
    const constrained = constrainPosition(
      'rectangle',
      positions,
      [0.008, 0.004],
    )

    const baseline = turf.distance(positions[0], positions[1], {
      units: 'meters',
    })
    const depth = turf.distance(positions[1], constrained, { units: 'meters' })
    expect(depth).toBeCloseTo(baseline, 0)
  })

  it('keeps the square on the side the cursor is on', () => {
    const positions: Position[] = [
      [0, 0],
      [0.01, 0],
    ]
    const above = constrainPosition('rectangle', positions, [0.008, 0.004])
    const below = constrainPosition('rectangle', positions, [0.008, -0.004])
    expect(Math.sign(above[1])).toBe(-Math.sign(below[1]))
  })

  it('holds a baseline to a round angle', () => {
    // Just off due east; shift should pull it straight.
    const constrained = constrainPosition('rectangle', [[0, 0]], [0.01, 0.0004])
    const bearing = turf.bearing(turf.point([0, 0]), turf.point(constrained))
    expect(Math.round(bearing) % 15).toBe(0)
  })

  it('rounds a circle to a radius someone would have chosen', () => {
    const centre: Position = [0, 0]
    const rough = turf.destination(turf.point(centre), 480, 90, {
      units: 'meters',
    }).geometry.coordinates
    const constrained = constrainPosition('circle', [centre], rough)
    expect(turf.distance(centre, constrained, { units: 'meters' })).toBeCloseTo(
      500,
      0,
    )
  })

  it('leaves a pin exactly where it was put', () => {
    expect(constrainPosition('pin', [], [1, 2])).toEqual([1, 2])
  })
})

describe('smoothStroke', () => {
  /** A shaky hand: a straight run with jitter on every other point. */
  const shaky: Position[] = Array.from({ length: 40 }, (_unused, i) => [
    i * 0.0001,
    (i % 2 ? 1 : -1) * 0.000004,
  ])

  it('drops the points a hand leaves that the shape does not need', () => {
    expect(smoothStroke(shaky).length).toBeLessThan(shaky.length)
  })

  it('never hands back more points than it was given', () => {
    // A canvas is saved whole and encrypted whole, so a stroke that grew
    // while being tidied would be paid for on every save.
    const wavy: Position[] = Array.from({ length: 60 }, (_unused, i) => [
      i * 0.0002,
      Math.sin(i / 4) * 0.0004,
    ])
    expect(smoothStroke(wavy).length).toBeLessThanOrEqual(wavy.length)
  })

  it('rounds what is left, so the line reads as deliberate', () => {
    const smoothed = smoothStroke([
      [0, 0],
      [1, 0],
      [1, 1],
    ])
    // Chaikin cuts the corner, so the turn is no longer on the original point.
    expect(smoothed).not.toContainEqual([1, 0])
    expect(smoothed[0]).toEqual([0, 0])
    expect(smoothed[smoothed.length - 1]).toEqual([1, 1])
  })

  it('leaves a stroke too short to smooth alone', () => {
    expect(
      smoothStroke([
        [0, 0],
        [1, 1],
      ]),
    ).toEqual([
      [0, 0],
      [1, 1],
    ])
  })

  it('keeps the stroke roughly where it was drawn', () => {
    const smoothed = smoothStroke(shaky)
    const xs = smoothed.map(p => p[0])
    expect(Math.min(...xs)).toBeCloseTo(0, 5)
    expect(Math.max(...xs)).toBeCloseTo(0.0039, 3)
  })
})
