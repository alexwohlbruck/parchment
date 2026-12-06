import { describe, expect, test } from 'vitest'
import { climbCategory, detectClimbs } from './climbs'
import type { ChartDataPoint } from './elevation-profile'

/** A profile sampled every 10 m from piecewise-linear [distance, elevation] corners. */
function profile(...corners: Array<[number, number]>): ChartDataPoint[] {
  const out: ChartDataPoint[] = []
  for (let c = 0; c < corners.length - 1; c++) {
    const [d0, e0] = corners[c]
    const [d1, e1] = corners[c + 1]
    for (let d = d0; d < d1; d += 10) out.push({ distance: d, elevation: e0 + ((e1 - e0) * (d - d0)) / (d1 - d0) })
  }
  const [d, e] = corners[corners.length - 1]
  out.push({ distance: d, elevation: e })
  return out
}

describe('climbCategory', () => {
  test('uses length × grade thresholds from Cat 4 to HC', () => {
    expect(climbCategory(7_999)).toBeNull()
    expect(climbCategory(8_000)).toBe('4')
    expect(climbCategory(20_000)).toBe('3')
    expect(climbCategory(40_000)).toBe('2')
    expect(climbCategory(70_000)).toBe('1')
    expect(climbCategory(120_000)).toBe('HC')
  })
})

describe('detectClimbs', () => {
  test('finds one steady climb between flats, with its length, gain and grade', () => {
    const climbs = detectClimbs(profile([0, 100], [1000, 100], [4000, 280], [5000, 280]))
    expect(climbs).toHaveLength(1)
    const [climb] = climbs
    expect(climb.length).toBeGreaterThan(2800)
    expect(climb.length).toBeLessThan(3200)
    expect(climb.gain).toBeGreaterThan(170)
    expect(climb.averageGrade).toBeCloseTo(6, 0)
    expect(climb.category).toBe('3')
  })

  test('folds a small dip into the climb around it', () => {
    const climbs = detectClimbs(profile([0, 0], [1000, 60], [1100, 55], [2000, 110]))
    expect(climbs).toHaveLength(1)
    expect(climbs[0].gain).toBeGreaterThan(100)
  })

  test('splits two climbs separated by a real descent', () => {
    const climbs = detectClimbs(profile([0, 0], [1000, 60], [2000, 0], [3000, 60]))
    expect(climbs).toHaveLength(2)
  })

  test('ignores bumps too short, too low or too gentle to count', () => {
    expect(detectClimbs(profile([0, 0], [150, 12], [400, 12]))).toEqual([])
    expect(detectClimbs(profile([0, 0], [500, 10]))).toEqual([])
    expect(detectClimbs(profile([0, 0], [3000, 45]))).toEqual([])
  })

  test('takes the steepest 100 m as the max grade', () => {
    const [climb] = detectClimbs(profile([0, 0], [500, 20], [700, 50], [1200, 70]))
    expect(climb.maxGrade).toBeGreaterThan(10)
    expect(climb.maxGrade).toBeGreaterThan(climb.averageGrade)
  })
})
