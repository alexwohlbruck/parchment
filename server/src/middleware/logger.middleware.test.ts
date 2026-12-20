import { afterEach, beforeEach, describe, expect, spyOn, test } from 'bun:test'
import { Elysia, t } from 'elysia'
import { trace, type Span, type Tracer } from '@opentelemetry/api'
import * as logger from '../lib/logger'
import { loggerMiddleware } from './logger.middleware'

let records: Record<string, unknown>[] = []
let spanAttributes: Record<string, unknown> = {}

const fakeSpan = {
  setAttribute: () => fakeSpan,
  setStatus: () => fakeSpan,
  recordException: () => {},
  end: () => {},
} as unknown as Span

const spies: { mockRestore(): void }[] = []

beforeEach(() => {
  records = []
  spanAttributes = {}
  spies.push(
    spyOn(logger, 'emitLogRecord').mockImplementation((_level, _msg, payload) => {
      records.push(payload as Record<string, unknown>)
    }),
    spyOn(trace, 'getTracer').mockImplementation(
      () =>
        ({
          startSpan: (_name: string, options?: { attributes?: Record<string, unknown> }) => {
            spanAttributes = options?.attributes ?? {}
            return fakeSpan
          },
        }) as unknown as Tracer,
    ),
  )
})

afterEach(() => {
  while (spies.length) spies.pop()!.mockRestore()
})

const app = new Elysia().use(loggerMiddleware).get('/fail', ({ set }) => {
  set.status = 400
  return 'nope'
})

const validated = new Elysia()
  .use(loggerMiddleware)
  .post('/sessions', () => 'ok', { body: t.Object({ email: t.String(), code: t.String(), deviceName: t.String() }) })

const http = () => records[0]!.http as { query: Record<string, string>; ip: string }

describe('loggerMiddleware', () => {
  test('redacts secrets in the logged query and traced URL', async () => {
    await app.handle(new Request('http://localhost/fail?ticket=t1&code=c1&state=s1&q=coffee'))

    expect(http().query).toEqual({
      ticket: '[redacted]',
      code: '[redacted]',
      state: '[redacted]',
      q: 'coffee',
    })
    const tracedUrl = String(spanAttributes['http.url'])
    expect(tracedUrl).toContain('q=coffee')
    for (const secret of ['t1', 'c1', 's1']) expect(tracedUrl).not.toContain(secret)
  })

  test('logs the address the trusted proxy saw, not the spoofable leftmost one', async () => {
    await app.handle(
      new Request('http://localhost/fail', {
        headers: { 'x-forwarded-for': '6.6.6.6, 1.2.3.4' },
      }),
    )

    expect(http().ip).toBe('1.2.3.4')
  })

  test('names the fields a body failed validation on, never the values sent', async () => {
    await validated.handle(
      new Request('http://localhost/sessions', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ email: 'reviewer@example.com', code: '48151623' }),
      }),
    )

    const logged = JSON.stringify(records)
    expect(logged).not.toContain('48151623')
    expect(logged).toContain('deviceName')
  })
})
