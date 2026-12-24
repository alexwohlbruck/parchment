import { describe, it, expect, beforeEach, afterEach, mock } from 'bun:test'

/**
 * Where Barrelman lives.
 *
 * Previews clone the whole database, integration config included, so every
 * preview inherits whichever Barrelman the source instance pointed at. The
 * env override is what lets a branch talk to its own Barrelman without
 * editing a record that other instances share — so it has to actually win
 * over the configured host, and has to leave the normal path alone when unset.
 */

let configured: { host?: string; apiKey?: string } | undefined

mock.module('..', () => ({
  integrationManager: {
    getConfiguredIntegrations: () => (
      configured ? [{ integrationId: 'barrelman', config: configured }] : []
    ),
  },
}))

const { requestBarrelman, resolveBarrelmanConfig, resolveLandmarksConfig } = await import('./barrelman.service')

const ORIGINAL = {
  host: process.env.BARRELMAN_HOST,
  apiKey: process.env.BARRELMAN_API_KEY,
  landmarksHost: process.env.LANDMARKS_HOST,
  landmarksKey: process.env.LANDMARKS_API_KEY,
}

beforeEach(() => {
  configured = { host: 'https://barrelman.example', apiKey: 'configured-key' }
  delete process.env.BARRELMAN_HOST
  delete process.env.BARRELMAN_API_KEY
  delete process.env.LANDMARKS_HOST
  delete process.env.LANDMARKS_API_KEY
})

afterEach(() => {
  if (ORIGINAL.host) process.env.BARRELMAN_HOST = ORIGINAL.host
  else delete process.env.BARRELMAN_HOST
  if (ORIGINAL.apiKey) process.env.BARRELMAN_API_KEY = ORIGINAL.apiKey
  else delete process.env.BARRELMAN_API_KEY
  if (ORIGINAL.landmarksHost) process.env.LANDMARKS_HOST = ORIGINAL.landmarksHost
  else delete process.env.LANDMARKS_HOST
  if (ORIGINAL.landmarksKey) process.env.LANDMARKS_API_KEY = ORIGINAL.landmarksKey
  else delete process.env.LANDMARKS_API_KEY
})

describe('resolveBarrelmanConfig', () => {
  it('uses the configured integration when no override is set', () => {
    expect(resolveBarrelmanConfig()).toEqual({
      host: 'https://barrelman.example',
      apiKey: 'configured-key',
    })
  })

  it('lets the environment override the configured host', () => {
    process.env.BARRELMAN_HOST = 'http://127.0.0.1:5001'

    expect(resolveBarrelmanConfig()?.host).toBe('http://127.0.0.1:5001')
  })

  it('keeps the configured key, so pointing elsewhere needs one variable', () => {
    process.env.BARRELMAN_HOST = 'http://127.0.0.1:5001'

    expect(resolveBarrelmanConfig()?.apiKey).toBe('configured-key')
  })

  it('takes an override key when the target needs a different one', () => {
    process.env.BARRELMAN_HOST = 'http://127.0.0.1:5001'
    process.env.BARRELMAN_API_KEY = 'local-key'

    expect(resolveBarrelmanConfig()?.apiKey).toBe('local-key')
  })

  it('works with no integration configured at all', () => {
    configured = undefined
    process.env.BARRELMAN_HOST = 'http://127.0.0.1:5001'

    expect(resolveBarrelmanConfig()).toEqual({
      host: 'http://127.0.0.1:5001',
      apiKey: undefined,
    })
  })

  it('reports nothing when neither source names a host', () => {
    configured = undefined

    expect(resolveBarrelmanConfig()?.host).toBeUndefined()
  })
})

describe('resolveLandmarksConfig', () => {
  it('follows Barrelman when no landmarks host is set', () => {
    process.env.BARRELMAN_HOST = 'http://127.0.0.1:5001'
    const barrelman = resolveBarrelmanConfig()
    expect(barrelman).toBeDefined()
    expect(resolveLandmarksConfig()).toEqual(barrelman!)
  })

  it('moves to its own host without taking the basemap with it', () => {
    process.env.LANDMARKS_HOST = 'http://127.0.0.1:5011'
    process.env.LANDMARKS_API_KEY = 'landmarks-key'
    expect(resolveLandmarksConfig()).toEqual({ host: 'http://127.0.0.1:5011', apiKey: 'landmarks-key' })
    expect(resolveBarrelmanConfig()?.host).toBe('https://barrelman.example')
  })

  it('never sends the Barrelman key to a different host', () => {
    process.env.LANDMARKS_HOST = 'https://landmarks.example'
    expect(resolveLandmarksConfig()).toEqual({ host: 'https://landmarks.example', apiKey: undefined })
  })
})

describe('requestBarrelman', () => {
  const realFetch = globalThis.fetch
  afterEach(() => { globalThis.fetch = realFetch })

  it('posts a body as JSON with the service key', async () => {
    const calls: { url: string; init: RequestInit }[] = []
    globalThis.fetch = mock(async (url: string, init: RequestInit) => {
      calls.push({ url, init })
      return new Response('{"ok":true}')
    }) as unknown as typeof fetch

    const res = await requestBarrelman('/route/corridor', {}, { body: { line: [[1, 2], [3, 4]] } })

    expect(await res.json()).toEqual({ ok: true })
    expect(calls[0].url).toBe('https://barrelman.example/route/corridor?')
    expect(calls[0].init.method).toBe('POST')
    expect(calls[0].init.body).toBe('{"line":[[1,2],[3,4]]}')
    expect(calls[0].init.headers).toEqual({ Authorization: 'Bearer configured-key', 'Content-Type': 'application/json' })
  })

  it('stays a GET without a body', async () => {
    let init: RequestInit | undefined
    globalThis.fetch = mock(async (_url: string, i: RequestInit) => {
      init = i
      return new Response('{}')
    }) as unknown as typeof fetch

    await requestBarrelman('/route/graph', { bbox: '1,2,3,4' })

    expect(init?.method).toBeUndefined()
    expect(init?.body).toBeUndefined()
  })
})
