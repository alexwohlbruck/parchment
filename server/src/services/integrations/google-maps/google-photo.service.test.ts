import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'

let apiKey: string | undefined = 'google-key'
mock.module('../index', () => ({
  integrationManager: {
    getConfiguredIntegrations: () =>
      apiKey ? [{ integrationId: 'google-maps', config: { apiKey } }] : [],
  },
}))
mock.module('../../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const { isGooglePhotoRef, resolveGooglePhoto } = await import('./google-photo.service')

const realFetch = globalThis.fetch
let calls: [string, RequestInit | undefined][] = []
let respond: () => Response

beforeEach(() => {
  apiKey = 'google-key'
  calls = []
  respond = () =>
    new Response(null, { status: 302, headers: { location: 'https://lh3.googleusercontent.com/p/abc=s200' } })
  globalThis.fetch = (async (url: string | URL, init?: RequestInit) => {
    calls.push([String(url), init])
    return respond()
  }) as typeof fetch
})

afterAll(() => {
  globalThis.fetch = realFetch
})

describe('isGooglePhotoRef', () => {
  test('accepts a photo reference and rejects anything path- or query-like', () => {
    expect(isGooglePhotoRef('AUc7tXV-9_abc')).toBe(true)
    expect(isGooglePhotoRef('../secrets')).toBe(false)
    expect(isGooglePhotoRef('abc&key=x')).toBe(false)
    expect(isGooglePhotoRef('')).toBe(false)
  })
})

describe('resolveGooglePhoto', () => {
  test('hands out the keyless image Google redirects to', async () => {
    expect(await resolveGooglePhoto('ref-1')).toEqual({
      location: 'https://lh3.googleusercontent.com/p/abc=s200',
    })
    expect(calls[0][0]).toContain('photo_reference=ref-1')
    expect(calls[0][0]).toContain('key=google-key')
    expect(calls[0][1]?.redirect).toBe('manual')
  })

  test('asks Google once per reference', async () => {
    await resolveGooglePhoto('ref-2')
    await resolveGooglePhoto('ref-2')
    expect(calls).toHaveLength(1)
  })

  test('reports a reference Google does not redirect as not found, and retries it later', async () => {
    respond = () => new Response('bad', { status: 400 })
    expect(await resolveGooglePhoto('ref-3')).toBe('not-found')
    await resolveGooglePhoto('ref-3')
    expect(calls).toHaveLength(2)
  })

  test('never follows a redirect to a non-https location', async () => {
    respond = () => new Response(null, { status: 302, headers: { location: 'http://example.test/x' } })
    expect(await resolveGooglePhoto('ref-4')).toBe('not-found')
  })

  test('needs Google Maps configured', async () => {
    apiKey = undefined
    expect(await resolveGooglePhoto('ref-5')).toBe('not-configured')
    expect(calls).toHaveLength(0)
  })
})
