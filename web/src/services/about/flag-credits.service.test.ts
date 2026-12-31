import { afterEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/lib/api', () => ({ api: { defaults: { baseURL: 'https://api.test' } } }))

import { fetchFlagCredits } from './flag-credits.service'

afterEach(() => vi.unstubAllGlobals())

const answer = (respond: () => Promise<Response>) => {
  const fetch = vi.fn(respond)
  vi.stubGlobal('fetch', fetch)
  return fetch
}

describe('fetchFlagCredits', () => {
  it('asks the server the map asks', async () => {
    const fetch = answer(async () => Response.json({ credits: [] }))
    expect(await fetchFlagCredits()).toEqual([])
    expect(fetch).toHaveBeenCalledWith('https://api.test/proxy/barrelman/objects/flags/credits')
  })

  it('is empty offline, on an older server and for a page instead of a list', async () => {
    answer(async () => { throw new TypeError('offline') })
    expect(await fetchFlagCredits()).toEqual([])
    answer(async () => new Response('Not found', { status: 404 }))
    expect(await fetchFlagCredits()).toEqual([])
    answer(async () => new Response('<html>'))
    expect(await fetchFlagCredits()).toEqual([])
  })
})
