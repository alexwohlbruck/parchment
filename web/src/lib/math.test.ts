import { describe, expect, it } from 'vitest'
import { clamp, toDeg, toRad } from './math'

describe('clamp', () => {
  it('returns the value when it is inside the range', () => {
    expect(clamp(5, 0, 10)).toBe(5)
  })

  it('pins to the nearer bound outside it', () => {
    expect(clamp(-1, 0, 10)).toBe(0)
    expect(clamp(15, 0, 10)).toBe(10)
  })

  it('keeps the bounds themselves', () => {
    expect(clamp(0, 0, 10)).toBe(0)
    expect(clamp(10, 0, 10)).toBe(10)
  })

  it('lets the upper bound win when the bounds cross', () => {
    expect(clamp(5, 8, 2)).toBe(2)
  })
})

describe('toRad and toDeg', () => {
  it('convert both ways', () => {
    expect(toRad(180)).toBe(Math.PI)
    expect(toDeg(Math.PI / 2)).toBe(90)
  })
})
