import { describe, expect, it } from 'vitest'
import type { Announcement } from './announcements'
import { isSpoken, isUrgent, speechDelivery, speechWindow } from './speech-delivery'

const step = (startDistance: number) => ({ startDistance }) as never
const maneuver = (phase: 'prepare' | 'approach' | 'now' | 'continue', at: number): Announcement => ({
  kind: 'maneuver',
  phase,
  step: step(at),
  distance: 0,
  then: null,
})
const reroute: Announcement = { kind: 'reroute' }
const hazard = (severity: string): Announcement => ({ kind: 'hazard', hazard: { severity } as never, distance: 100 })

describe('isSpoken', () => {
  it('speaks everything on "all" and nothing on "silent"', () => {
    expect(isSpoken('all', maneuver('now', 0))).toBe(true)
    expect(isSpoken('silent', reroute)).toBe(false)
  })

  it('speaks only alerts on "alerts"', () => {
    expect(isSpoken('alerts', maneuver('now', 0))).toBe(false)
    expect(isSpoken('alerts', reroute)).toBe(true)
  })
})

describe('isUrgent', () => {
  it('is urgent for a turn happening now and a severe hazard', () => {
    expect(isUrgent(maneuver('now', 0))).toBe(true)
    expect(isUrgent(hazard('high'))).toBe(true)
  })

  it('is not urgent for an early prompt, a mild hazard or anything else', () => {
    expect(isUrgent(maneuver('approach', 0))).toBe(false)
    expect(isUrgent(hazard('low'))).toBe(false)
    expect(isUrgent(reroute)).toBe(false)
  })
})

describe('speechWindow', () => {
  const steps = [step(0), step(300), step(900)]

  it('gives an early prompt until its own turn', () => {
    expect(speechWindow(maneuver('approach', 300), steps, 100, 10, true)).toBe(20)
  })

  it('gives a "now" prompt until the step after its turn', () => {
    expect(speechWindow(maneuver('now', 300), steps, 290, 10, true)).toBe(61)
  })

  it('gives other speech until the next step ahead of the traveller', () => {
    expect(speechWindow(reroute, steps, 100, 10, true)).toBe(20)
    expect(speechWindow(reroute, steps, 299.5, 10, true)).toBeCloseTo(60.05)
  })

  it('is unknown when adaptive speech is off, the traveller is slow, or no step is ahead', () => {
    expect(speechWindow(reroute, steps, 100, 10, false)).toBeUndefined()
    expect(speechWindow(reroute, steps, 100, 0.5, true)).toBeUndefined()
    expect(speechWindow(reroute, steps, 950, 10, true)).toBeUndefined()
  })
})

describe('speechDelivery', () => {
  const long = 'In two hundred feet turn right then immediately keep left'

  it('keeps the preferred rate and at least 8 s of queue life with no window', () => {
    expect(speechDelivery('Turn left', 1.15)).toEqual({ rate: 1.15, maxAgeMs: 8000 })
  })

  it('caps queue life at 30 s for very long speech', () => {
    const text = Array(200).fill('word').join(' ')
    expect(speechDelivery(text, 1).maxAgeMs).toBe(30_000)
  })

  it('speeds up and expires sooner when the window is short', () => {
    expect(speechDelivery(long, 1, 2)).toEqual({ rate: 1.5, maxAgeMs: 2000 })
  })

  it('never expires in under half a second, even past the deadline', () => {
    expect(speechDelivery(long, 1, 0.1).maxAgeMs).toBe(500)
    expect(speechDelivery(long, 1, -3).maxAgeMs).toBe(500)
  })

  it('treats a zero window as no window', () => {
    expect(speechDelivery('Turn left', 1, 0).maxAgeMs).toBe(8000)
  })
})
