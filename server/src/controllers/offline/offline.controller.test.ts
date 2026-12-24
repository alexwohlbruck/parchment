import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { gunzipSync } from 'node:zlib'
import { authMockModule, setAuthUser, resetAuth } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'

const calls: { path: string; query: Record<string, unknown>; options: Record<string, unknown> }[] = []
let upstream = () => new Response('{"profile":"driving","edges":[]}')

mock.module('../../services/integrations/barrelman/barrelman.service', () => ({
  requestBarrelman: async (path: string, query: Record<string, unknown>, options: Record<string, unknown>) => {
    calls.push({ path, query, options })
    return upstream()
  },
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const offline = (await import('./offline.controller')).default
const app = createTestApp(offline)

const geometry = [{ lat: 35.22, lng: -80.84 }, { lat: 35.23, lng: -80.841 }]

beforeEach(() => {
  resetAuth()
  calls.length = 0
  upstream = () => new Response('{"profile":"driving","edges":[]}')
})

describe('POST /offline/corridor', () => {
  test('forwards the route to Barrelman as [lng, lat] with the radii', async () => {
    const res = await req(app).post('/offline/corridor', { body: { geometry, radius: 500 } })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ profile: 'driving', edges: [] })
    expect(calls).toHaveLength(1)
    expect(calls[0].path).toBe('/route/corridor')
    expect(calls[0].options.body).toEqual({ line: [[-80.84, 35.22], [-80.841, 35.23]], radius: 500 })
  })

  test('gzips the package when the app accepts it', async () => {
    const response = await createTestApp(offline).handle(new Request('http://localhost/offline/corridor', {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'accept-encoding': 'gzip' },
      body: JSON.stringify({ geometry }),
    }))

    expect(response.headers.get('content-encoding')).toBe('gzip')
    expect(JSON.parse(gunzipSync(Buffer.from(await response.arrayBuffer())).toString())).toEqual({ profile: 'driving', edges: [] })
  })

  test('passes an upstream error through', async () => {
    upstream = () => new Response('{"error":"line may have at most 5000 points"}', { status: 400 })

    const res = await req(app).post('/offline/corridor', { body: { geometry } })

    expect(res.status).toBe(400)
  })

  test('rejects a route with one point or out-of-range radii before calling Barrelman', async () => {
    expect((await req(app).post('/offline/corridor', { body: { geometry: geometry.slice(0, 1) } })).status).toBe(422)
    expect((await req(app).post('/offline/corridor', { body: { geometry, radius: 50 } })).status).toBe(422)
    expect(calls).toHaveLength(0)
  })

  test('needs a signed-in user', async () => {
    setAuthUser(null)

    expect((await req(app).post('/offline/corridor', { body: { geometry } })).status).toBe(401)
  })
})
