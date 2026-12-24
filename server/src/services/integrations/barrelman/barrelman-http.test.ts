import { afterAll, describe, expect, test } from 'bun:test'
import { createLimitedHttp, Semaphore } from './barrelman-http'

let failures = 0
const server = Bun.serve({
  port: 0,
  fetch(request) {
    const path = new URL(request.url).pathname
    if (path === '/restarting' && failures-- > 0) return new Response('Bad Gateway', { status: 502 })
    if (path === '/broken') return new Response('nope', { status: 500 })
    return Response.json({ ok: true })
  },
})
afterAll(() => server.stop(true))

const url = (path: string) => `http://localhost:${server.port}${path}`
const http = () => createLimitedHttp(new Semaphore(2), [1, 1, 1])

describe('barrelmanHttp restart retries', () => {
  test('rides out a restart that answers 502', async () => {
    failures = 2
    const response = await http().post(url('/restarting'), {})
    expect(response.data).toEqual({ ok: true })
  })

  test('gives up once the restart outlasts the retries', async () => {
    failures = 4
    await expect(http().get(url('/restarting'))).rejects.toMatchObject({ response: { status: 502 } })
  })

  test('does not retry a real error', async () => {
    await expect(http().get(url('/broken'))).rejects.toMatchObject({ response: { status: 500 } })
  })

  test('retries a refused connection', async () => {
    const closed = Bun.serve({ port: 0, fetch: () => new Response() })
    const port = closed.port
    closed.stop(true)
    const started = Date.now()
    await expect(http().get(`http://localhost:${port}/`)).rejects.toBeDefined()
    expect(Date.now() - started).toBeGreaterThanOrEqual(3)
  })
})
