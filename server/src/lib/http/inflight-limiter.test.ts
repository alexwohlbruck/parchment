import { expect, test } from 'bun:test'
import { InflightLimiter } from './inflight-limiter'

test('admits up to the limit per key and frees a slot on release, once', () => {
  const limiter = new InflightLimiter(2)
  const a = limiter.acquire('u1')!
  const b = limiter.acquire('u1')!
  expect(limiter.acquire('u1')).toBeNull()
  expect(limiter.acquire('u2')).not.toBeNull()
  a()
  a()
  expect(limiter.acquire('u1')).not.toBeNull()
  expect(limiter.acquire('u1')).toBeNull()
  b()
})
