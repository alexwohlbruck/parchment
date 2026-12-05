import { describe, expect, test } from 'vitest'
import { nearestLeg, splitLegs } from './route-legs'

const line = (...lngs: number[]): Array<[number, number]> => lngs.map(lng => [lng, 0])
const wp = (lng: number, lat = 0) => ({ lng, lat })

describe('splitLegs', () => {
  test('cuts at the vertex nearest each via-point', () => {
    const legs = splitLegs(line(0, 0.001, 0.002, 0.003, 0.004), [wp(0), wp(0.002, 0.00002), wp(0.004)])
    expect(legs).toEqual([line(0, 0.001, 0.002), line(0.002, 0.003, 0.004)])
  })

  test('an out-and-back splits on the way out, not the way back', () => {
    const geometry = line(0, 0.001, 0.002, 0.001, 0)
    const legs = splitLegs(geometry, [wp(0), wp(0.001), wp(0.002), wp(0)])
    expect(legs.map(l => l.length)).toEqual([2, 2, 3])
  })

  test('nothing to split without two waypoints', () => {
    expect(splitLegs(line(0, 1), [wp(0)])).toEqual([])
  })
})

describe('nearestLeg', () => {
  const legs = [line(0, 0.001), line(0.001, 0.002)]

  test('finds the leg and the projected point', () => {
    const hit = nearestLeg(legs, [0.0015, 0.0001])!
    expect(hit.leg).toBe(1)
    expect(hit.point[0]).toBeCloseTo(0.0015, 9)
    expect(hit.point[1]).toBeCloseTo(0, 9)
    expect(hit.meters).toBeGreaterThan(10)
    expect(hit.meters).toBeLessThan(12)
  })

  test('clamps to the end of a leg', () => {
    expect(nearestLeg(legs, [-0.01, 0])!.point).toEqual([0, 0])
  })

  test('null with no legs', () => {
    expect(nearestLeg([], [0, 0])).toBeNull()
  })
})
