import { describe, it, expect } from 'vitest'
import {
  bearingBetween,
  freeFrameArea,
  tripFramePoints,
} from './camera-framing'

describe('freeFrameArea', () => {
  it('uses the whole frame, inset, when nothing covers it', () => {
    const area = freeFrameArea(1000, 500, null, null)
    expect(area.box).toEqual({ x: 56, y: 38, width: 888, height: 424 })
    expect(area.wide).toBe(true)
  })

  it('takes the largest strip a panel leaves', () => {
    const area = freeFrameArea(1000, 500, null, {
      x: 0,
      y: 0,
      width: 400,
      height: 500,
    })
    expect(area.box.x).toBe(400 + 56)
    expect(area.box.width).toBe(600 - 112)
    expect(area.wide).toBe(true)
  })

  it('reports a tall strip as not wide', () => {
    expect(
      freeFrameArea(1000, 1000, null, { x: 0, y: 0, width: 700, height: 1000 })
        .wide,
    ).toBe(false)
  })

  it('uses it all when the panel covers nearly everything', () => {
    const area = freeFrameArea(1000, 500, null, {
      x: 10,
      y: 10,
      width: 980,
      height: 480,
    })
    expect(area.box).toEqual(freeFrameArea(1000, 500, null, null).box)
  })

  it('prefers a rect the host named over the panel', () => {
    const named = { x: 100, y: 100, width: 200, height: 400 }
    const area = freeFrameArea(1000, 500, named, {
      x: 0,
      y: 0,
      width: 400,
      height: 500,
    })
    expect(area.box).toEqual({ x: 128, y: 138, width: 144, height: 324 })
    expect(area.wide).toBe(false)
  })
})

describe('bearingBetween', () => {
  it('points north, east, south and west', () => {
    const o = { lng: 0, lat: 0 }
    expect(bearingBetween(o, { lng: 0, lat: 1 })).toBeCloseTo(0)
    expect(bearingBetween(o, { lng: 1, lat: 0 })).toBeCloseTo(90)
    expect(Math.abs(bearingBetween(o, { lng: 0, lat: -1 }))).toBeCloseTo(180)
    expect(bearingBetween(o, { lng: -1, lat: 0 })).toBeCloseTo(-90)
  })
})

describe('tripFramePoints', () => {
  const line = (n: number, at: number) =>
    Array.from({ length: n }, (_, i) => ({ lng: at, lat: i }))
  const plan = {
    trips: [
      {
        id: 'a',
        segments: [
          { mode: 'walking', geometry: line(2, 0) },
          { mode: 'transit', geometry: line(8, 1) },
          { mode: 'walking', geometry: line(2, 2) },
        ],
      },
      { id: 'b', segments: [{ mode: 'walking', geometry: line(3, 3) }] },
    ],
  } as never

  it('frames the shown trips whole', () => {
    expect(tripFramePoints(['a', 'b'], 'trips', plan)).toHaveLength(15)
    expect(tripFramePoints(['b'], 'trips', plan)).toHaveLength(3)
  })

  it('stops a quarter of the way along the first ride', () => {
    const pts = tripFramePoints(['a', 'b'], 'first-leg', plan)
    expect(pts).toHaveLength(2 + 2)
    expect(pts.at(-1)).toEqual({ lng: 1, lat: 1 })
  })

  it('is empty with no plan', () => {
    expect(tripFramePoints(['a'], 'trips', null)).toEqual([])
  })
})
