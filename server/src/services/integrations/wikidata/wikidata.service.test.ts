/**
 * Unit tests for Wikidata lookups.
 *
 * These feed optional place/brand decoration, so every failure path must
 * return null rather than throw — a Wikimedia outage should drop a logo, not
 * break a place page.
 *
 * Wikimedia rejects requests without a descriptive User-Agent (403), so the
 * brand-meta path asserts the header is sent. The two-step shape (entity claim
 * → Commons file URL) is also pinned, including the case where the entity has
 * no image claim and the second request must be skipped entirely.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createAxiosMock } from '../../../test/axios-mock'

const http = createAxiosMock()
mock.module('axios', () => http.module)

mock.module('../../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const {
  fetchWikidataBrandMeta,
} = await import('./wikidata.service')

const ok = (data: unknown) => ({ status: 200, data })

/** A Commons imageinfo response for a resolved file. */
const commonsResponse = (url: string) =>
  ok({ query: { pages: { '123': { imageinfo: [{ url }] } } } })

beforeEach(() => {
  http.reset()
})

describe('fetchWikidataBrandMeta', () => {
  const entity = (over: object = {}) =>
    ok({
      entities: {
        Q38076: {
          descriptions: { en: { value: 'Coffee chain' } },
          claims: { P154: [{ mainsnak: { datavalue: { value: 'Logo.svg' } } }] },
          ...over,
        },
      },
    })

  test('returns both the logo and the description', async () => {
    http.get
      .mockResolvedValueOnce(entity())
      .mockResolvedValueOnce(commonsResponse('https://commons.test/Logo.svg'))

    expect(await fetchWikidataBrandMeta('Q38076')).toEqual({
      logoUrl: 'https://commons.test/Logo.svg',
      description: 'Coffee chain',
    })
  })

  test('returns nulls without an id and makes no request', async () => {
    expect(await fetchWikidataBrandMeta(undefined)).toEqual({
      logoUrl: null,
      description: null,
    })
    expect(http.get).not.toHaveBeenCalled()
  })

  test('sends the descriptive User-Agent Wikimedia requires', async () => {
    http.get
      .mockResolvedValueOnce(entity())
      .mockResolvedValueOnce(commonsResponse('https://commons.test/Logo.svg'))

    await fetchWikidataBrandMeta('Q38076')

    // Without this Wikimedia answers 403.
    const headers = http.get.mock.calls[0][1].headers
    expect(headers['User-Agent']).toContain('Parchment/')
    expect(http.get.mock.calls[1][1].headers['User-Agent']).toContain('Parchment/')
  })

  test('requests only English for the default language', async () => {
    http.get.mockResolvedValueOnce(entity({ claims: {} }))

    await fetchWikidataBrandMeta('Q38076')

    expect(http.get.mock.calls[0][1].params.languages).toBe('en')
  })

  test('requests the locale with an English fallback', async () => {
    http.get.mockResolvedValueOnce(entity({ claims: {} }))

    await fetchWikidataBrandMeta('Q38076', 'es')

    expect(http.get.mock.calls[0][1].params.languages).toBe('es|en')
  })

  test('makes no request for an id that is not a Wikidata item', async () => {
    expect(await fetchWikidataBrandMeta('Q1&action=purge')).toEqual({ logoUrl: null, description: null })
    expect(http.get).not.toHaveBeenCalled()
  })

  test('prefers the requested language description', async () => {
    http.get.mockResolvedValueOnce(
      ok({
        entities: {
          Q38076: {
            descriptions: {
              es: { value: 'Cadena de café' },
              en: { value: 'Coffee chain' },
            },
            claims: {},
          },
        },
      }),
    )

    const meta = await fetchWikidataBrandMeta('Q38076', 'es')

    expect(meta.description).toBe('Cadena de café')
  })

  test('falls back to the English description', async () => {
    http.get.mockResolvedValueOnce(
      ok({
        entities: {
          Q38076: {
            descriptions: { en: { value: 'Coffee chain' } },
            claims: {},
          },
        },
      }),
    )

    const meta = await fetchWikidataBrandMeta('Q38076', 'de')

    expect(meta.description).toBe('Coffee chain')
  })

  test('skips the Commons request when there is no logo claim', async () => {
    http.get.mockResolvedValueOnce(entity({ claims: {} }))

    const meta = await fetchWikidataBrandMeta('Q38076')

    expect(meta.logoUrl).toBeNull()
    expect(http.get).toHaveBeenCalledTimes(1)
  })

  test('still returns the description when the logo lookup fails', async () => {
    http.get
      .mockResolvedValueOnce(entity())
      .mockResolvedValueOnce({ status: 500, data: {} })

    const meta = await fetchWikidataBrandMeta('Q38076')

    expect(meta.description).toBe('Coffee chain')
    expect(meta.logoUrl).toBeNull()
  })

  test('returns nulls for an unknown entity', async () => {
    http.get.mockResolvedValueOnce(ok({ entities: {} }))

    expect(await fetchWikidataBrandMeta('Q999999')).toEqual({
      logoUrl: null,
      description: null,
    })
  })

  test('swallows a network error', async () => {
    http.get.mockRejectedValueOnce(new Error('timeout'))

    expect(await fetchWikidataBrandMeta('Q38076')).toEqual({
      logoUrl: null,
      description: null,
    })
  })
})
