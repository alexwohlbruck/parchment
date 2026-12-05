import { describe, test, expect, mock } from 'bun:test'
import { Elysia } from 'elysia'

mock.module('../services/auth/access-token.service', () => ({
  isScopedTokenSecret: () => false,
  tokenRateProfile: async () => null,
}))

const { tieredRateLimitHandler } = await import('./rate-limit.middleware')

function appWithLimit() {
  return new Elysia()
    .derive(({ request }) => {
      const id = request.headers.get('x-user')
      return { user: id ? { id } : null }
    })
    .get('/thing', () => 'ok', {
      beforeHandle: tieredRateLimitHandler({ name: `test-${Math.random()}`, signedIn: 3, anonymous: 1 }),
    })
}

const call = (app: ReturnType<typeof appWithLimit>, headers: Record<string, string> = {}) =>
  app.handle(new Request('http://localhost/thing', { headers })).then((res) => res.status)

describe('tieredRateLimitHandler', () => {
  test('gives anonymous callers the smaller budget, per IP', async () => {
    const app = appWithLimit()
    expect(await call(app, { 'x-forwarded-for': '1.1.1.1' })).toBe(200)
    expect(await call(app, { 'x-forwarded-for': '1.1.1.1' })).toBe(429)
    expect(await call(app, { 'x-forwarded-for': '2.2.2.2' })).toBe(200)
  })

  test('gives each signed-in user their own, larger budget', async () => {
    const app = appWithLimit()
    for (let i = 0; i < 3; i++) expect(await call(app, { 'x-user': 'u1' })).toBe(200)
    expect(await call(app, { 'x-user': 'u1' })).toBe(429)
    expect(await call(app, { 'x-user': 'u2' })).toBe(200)
  })

  test('a signed-in user does not spend the anonymous budget of their IP', async () => {
    const app = appWithLimit()
    const ip = { 'x-forwarded-for': '3.3.3.3' }
    for (let i = 0; i < 3; i++) expect(await call(app, { ...ip, 'x-user': 'u3' })).toBe(200)
    expect(await call(app, ip)).toBe(200)
  })
})
