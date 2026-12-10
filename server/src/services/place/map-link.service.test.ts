import { describe, expect, test } from 'bun:test'
import { resolveMapLink } from './map-link.service'

function redirects(chain: Record<string, string>): typeof fetch {
  return (async (input: RequestInfo | URL) => {
    const location = chain[input.toString()]
    return new Response(null, { status: location ? 302 : 200, headers: location ? { location } : {} })
  }) as typeof fetch
}

describe('resolveMapLink', () => {
  test('follows a short link to the place it names', async () => {
    const fetcher = redirects({ 'https://maps.app.goo.gl/abc': 'https://www.google.com/maps/place/Park/@35.1,-80.1,17z' })
    expect(await resolveMapLink('https://maps.app.goo.gl/abc', fetcher)).toEqual({ intent: 'place', lat: 35.1, lng: -80.1, name: 'Park' })
  })

  test('stops at a redirect off the map hosts', async () => {
    const fetcher = redirects({ 'https://maps.app.goo.gl/abc': 'https://evil.example/maps/@1,2,3z' })
    expect(await resolveMapLink('https://maps.app.goo.gl/abc', fetcher)).toBeNull()
  })

  test('reads a full link without fetching', async () => {
    const fetcher = (() => {
      throw new Error('fetched')
    }) as unknown as typeof fetch
    expect(await resolveMapLink('https://maps.apple.com/?ll=1,2', fetcher)).toEqual({ intent: 'place', lat: 1, lng: 2 })
  })
})
