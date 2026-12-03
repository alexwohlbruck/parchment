import { describe, expect, test } from 'vitest'
import { buildPolylineDistances } from '@/lib/map/motion/constrained-track'
import {
  buildConstrainedTrack,
  buildFreeTrack,
  predictTransit,
  stopDistOnShape,
  type SampleRow,
  type ShapeCache,
} from '@/lib/transit/vehicle-tracks'

// A straight line east along the equator: 0.001° of longitude is about 111 m.
const polyline = [0, 0.001, 0.002, 0.003, 0.004].map(lng => ({ lat: 0, lng }))
const shape: ShapeCache = { polyline, distances: buildPolylineDistances(polyline) }
const T0 = 1_700_000_000_000

const row = (lng: number, atSec: number, extra: Partial<SampleRow> = {}): SampleRow => ({
  lat: 0,
  lng,
  timestamp: T0 + atSec * 1000,
  speed: null,
  heading: null,
  routeType: 3,
  nextStopId: null,
  nextStopArrival: null,
  ...extra,
})

describe('constrained tracks', () => {
  test('the first fix sits on the shape without moving', () => {
    const track = buildConstrainedTrack(undefined, row(0.001, 0, { speed: 99 }), shape, T0, [])
    expect(track.transitionDurationMs).toBe(0)
    expect(track.drConfidence).toBe(0)
    expect(track.smoothedSpeed).toBe(25)
    expect(track.targetDist).toBeCloseTo(111.2, 0)
    expect(predictTransit(track, T0 + 30_000).lng).toBeCloseTo(0.001, 6)
  })

  test('a fix ahead is glided to over the gap between fixes', () => {
    const first = buildConstrainedTrack(undefined, row(0.001, 0), shape, T0, [])
    const second = buildConstrainedTrack(first, row(0.002, 10), shape, T0 + 10_000, [])
    expect(second.blendFromDist).toBeCloseTo(first.targetDist, 3)
    expect(second.transitionDurationMs).toBe(10_000)
    const mid = predictTransit(second, T0 + 15_000)
    expect(mid.lng).toBeGreaterThan(0.0014)
    expect(mid.lng).toBeLessThan(0.0016)
    // Drawn every frame, as the layer does, it reaches the fix as the glide ends.
    for (let ms = 15_000; ms < 20_000; ms += 16) predictTransit(second, T0 + ms)
    expect(predictTransit(second, T0 + 20_000).lng).toBeCloseTo(0.002, 5)
  })

  test('the rendered position never runs backwards or past the end of the shape', () => {
    const first = buildConstrainedTrack(undefined, row(0.001, 0), shape, T0, [])
    const second = buildConstrainedTrack(first, row(0.0039, 10), shape, T0 + 10_000, [])
    let last = -Infinity
    for (let t = 10; t <= 120; t += 5) {
      const lng = predictTransit(second, T0 + t * 1000).lng
      expect(lng).toBeGreaterThanOrEqual(last - 1e-12)
      expect(lng).toBeLessThanOrEqual(0.004 + 1e-9)
      last = lng
    }
  })
})

describe('free tracks', () => {
  test('the first fix holds still, and the next is blended towards', () => {
    const first = buildFreeTrack(undefined, row(0.001, 0, { heading: 90 }), T0)
    expect(first.kind).toBe('free')
    expect(predictTransit(first, T0 + 5_000)).toEqual({ lat: 0, lng: 0.001 })
    const second = buildFreeTrack(first, row(0.002, 10, { heading: 90 }), T0 + 10_000)
    expect(second.drConfidence).toBeLessThanOrEqual(0.5)
    const mid = predictTransit(second, T0 + 12_000).lng
    expect(mid).toBeGreaterThan(0.001)
  })
})

describe('stopDistOnShape', () => {
  const stops = [{ stopId: '101', lat: 0, lng: 0.002 }]
  const { cumulativeDistances, totalLength } = shape.distances
  const at = (id: string | null) => stopDistOnShape(stops, id, polyline, cumulativeDistances, totalLength)

  test('matches a stop by id or by either side of a direction suffix', () => {
    expect(at('101')).toBeCloseTo(222.4, 0)
    expect(at('101N')).toBeCloseTo(222.4, 0)
    expect(at('10')).toBeCloseTo(222.4, 0)
  })

  test('an unknown stop has no distance', () => {
    expect(at('999')).toBeNull()
    expect(at(null)).toBeNull()
    expect(stopDistOnShape([], '101', polyline, cumulativeDistances, totalLength)).toBeNull()
  })
})
