import { describe, expect, test } from 'bun:test'
import { acceptsGzip, etagMatches, tileEtag } from './tile-negotiation'

describe('acceptsGzip', () => {
  test('reads a token list', () => {
    expect(acceptsGzip('br, gzip')).toBe(true)
    expect(acceptsGzip('GZIP')).toBe(true)
    expect(acceptsGzip('*')).toBe(true)
    expect(acceptsGzip('br, zstd')).toBe(false)
    expect(acceptsGzip(undefined)).toBe(false)
  })

  test('gzip;q=0 means not gzip', () => {
    expect(acceptsGzip('gzip;q=0, br')).toBe(false)
    expect(acceptsGzip('gzip; q = 0')).toBe(false)
    expect(acceptsGzip('gzip;q=0.5')).toBe(true)
  })
})

describe('etagMatches', () => {
  const etag = tileEtag(new Uint8Array([1, 2, 3]).buffer as ArrayBuffer)

  test('the tag is weak and stable for the same bytes', () => {
    expect(etag).toMatch(/^W\/"[0-9a-z]+"$/)
    expect(tileEtag(new Uint8Array([1, 2, 3]).buffer as ArrayBuffer)).toBe(etag)
  })

  test('matches weak or strong forms, in a list, and *', () => {
    expect(etagMatches(etag, etag)).toBe(true)
    expect(etagMatches(etag.replace(/^W\//, ''), etag)).toBe(true)
    expect(etagMatches(`"other", ${etag}`, etag)).toBe(true)
    expect(etagMatches('*', etag)).toBe(true)
    expect(etagMatches('"other"', etag)).toBe(false)
    expect(etagMatches(undefined, etag)).toBe(false)
  })
})
