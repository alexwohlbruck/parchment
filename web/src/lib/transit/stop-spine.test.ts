import { describe, expect, test } from 'vitest'
import { interpolateAlongStops, timetablePosition } from '@/lib/transit/stop-spine'

describe('interpolateAlongStops', () => {
  const centers = [10, 50, 130]
  test('places a distance between the two stops it falls between', () => {
    expect(interpolateAlongStops(centers, [0, 100, 300], 50)).toBe(30)
    expect(interpolateAlongStops(centers, [0, 100, 300], 200)).toBe(90)
  })
  test('pins a point off the drawn path to the nearest end', () => {
    expect(interpolateAlongStops(centers, [0, 100, 300], -40)).toBe(10)
    expect(interpolateAlongStops(centers, [0, 100, 300], 900)).toBe(130)
  })
  test('works when the stops are listed against the direction of travel', () => {
    expect(interpolateAlongStops(centers, [300, 100, 0], 200)).toBe(30)
    expect(interpolateAlongStops(centers, [300, 100, 0], 0)).toBe(130)
  })
  test('two stops at the same distance do not divide by zero', () => {
    expect(interpolateAlongStops([10, 50], [100, 100], 100)).toBe(10)
  })
})

describe('timetablePosition', () => {
  const centers = [10, 50, 130]
  test('sits between the last call made and the next, skipping untimed stops', () => {
    expect(timetablePosition(centers, [0, 100, 300], 50)).toBe(30)
    expect(timetablePosition(centers, [0, null, 300], 150)).toBe(70)
  })
  test('waits at the first timed stop before the run starts', () => {
    expect(timetablePosition(centers, [null, 100, 300], 20)).toBe(50)
  })
  test('has no position once the run has finished or when it has no times', () => {
    expect(timetablePosition(centers, [0, 100, 300], 300)).toBeNull()
    expect(timetablePosition(centers, [null, null, null], 5)).toBeNull()
  })
})
