import { describe, test, expect, mock } from 'bun:test'
import { Elysia } from 'elysia'

const profiles: Record<string, { tokenId: string; unlimited: boolean }> = {
  pat_unlimited: { tokenId: 'tok-unlimited', unlimited: true },
  pat_ordinary: { tokenId: 'tok-ordinary', unlimited: false },
}

mock.module('../services/auth/access-token.service', () => ({
  isScopedTokenSecret: (secret: string) => secret.startsWith('pat_'),
  tokenRateProfile: async (secret: string) => profiles[secret] ?? null,
}))

const { byIp, rateLimitHandler } = await import('./rate-limit.middleware')

function appWithLimit(limit: number) {
  return new Elysia().get('/thing', () => 'ok', {
    beforeHandle: rateLimitHandler({ name: `test-${Math.random()}`, limit }, byIp),
  })
}

const call = (app: { handle: (request: Request) => Promise<Response> }, token?: string) =>
  app.handle(
    new Request('http://localhost/thing', {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    }),
  )

describe('rate limit exemption', () => {
  test('an unlimited API key is never limited', async () => {
    const app = appWithLimit(1)
    for (let i = 0; i < 5; i++) expect((await call(app, 'pat_unlimited')).status).toBe(200)
  })

  test('an ordinary API key is limited like anyone else', async () => {
    const app = appWithLimit(1)
    expect((await call(app, 'pat_ordinary')).status).toBe(200)
    const limited = await call(app, 'pat_ordinary')
    expect(limited.status).toBe(429)
    expect(limited.headers.get('retry-after')).toBeTruthy()
  })

  test('an unknown key gets no exemption', async () => {
    const app = appWithLimit(1)
    await call(app, 'pat_forged')
    expect((await call(app, 'pat_forged')).status).toBe(429)
  })
})
