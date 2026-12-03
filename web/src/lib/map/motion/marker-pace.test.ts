import { describe, expect, it } from 'vitest'
import { markerStep } from './marker-pace'

const ORIGIN = { lat: 35, lng: -80 }
const M_PER_DEG_LAT = 111_195

/** Heads north at `mps`. */
const moving = (mps: number) => (time: number) => ({
  lat: ORIGIN.lat + (mps * time) / 1000 / M_PER_DEG_LAT,
  lng: ORIGIN.lng,
})

describe('markerStep', () => {
  it('draws a dot that has never been drawn', () => {
    expect(markerStep(moving(0), 0, null, 1).move).toBe(true)
  })

  it('holds a walker until half a pixel has gone by, then says when to look again', () => {
    const step = markerStep(moving(1.4), 100, ORIGIN, 1)
    expect(step.move).toBe(false)
    expect(step.next).toBeCloseTo(((0.5 - 0.14) / 1.4) * 1000, -1)
  })

  it('moves once the dot is a step away', () => {
    const step = markerStep(moving(1.4), 800, ORIGIN, 1)
    expect(step.move).toBe(true)
  })

  it('keeps every frame for a dot crossing pixels faster than the display', () => {
    const step = markerStep(moving(30), 16, ORIGIN, 0.25)
    expect(step.move).toBe(true)
    expect(step.next).toBeLessThan(16)
  })

  it('never sleeps past the cap, so a zoom change is picked up', () => {
    expect(markerStep(moving(1.4), 0, ORIGIN, 500).next).toBe(500)
  })

  it('settles a stopped dot on its exact position and is done', () => {
    const rest = { lat: ORIGIN.lat + 0.5 / M_PER_DEG_LAT, lng: ORIGIN.lng }
    const step = markerStep(() => rest, 0, ORIGIN, 50)
    expect(step).toMatchObject({ move: true, next: 'done' })
    expect(markerStep(() => rest, 0, rest, 50)).toMatchObject({ move: false, next: 'done' })
  })
})
