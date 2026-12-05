import { describe, test, expect } from 'bun:test'
import { RateLimiter } from './rate-limit.middleware'

describe('RateLimiter', () => {
  test('allows up to the limit, then reports seconds until the window resets', () => {
    const limiter = new RateLimiter(2, 60_000)
    expect(limiter.hit('a', 0)).toBe(0)
    expect(limiter.hit('a', 1_000)).toBe(0)
    expect(limiter.hit('a', 30_000)).toBe(30)
  })

  test('opens a fresh window once the old one ends', () => {
    const limiter = new RateLimiter(1, 60_000)
    limiter.hit('a', 0)
    expect(limiter.hit('a', 59_999)).toBe(1)
    expect(limiter.hit('a', 60_000)).toBe(0)
  })

  test('keys have independent budgets', () => {
    const limiter = new RateLimiter(1, 60_000)
    limiter.hit('a', 0)
    expect(limiter.hit('b', 0)).toBe(0)
  })

  test('drops expired buckets so one-off keys do not accumulate', () => {
    const limiter = new RateLimiter(1, 60_000)
    for (let i = 0; i < 100; i++) limiter.hit(`ip-${i}`, 0)
    limiter.hit('later', 120_000)
    expect(limiter.size).toBe(1)
  })
})
