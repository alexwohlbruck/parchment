import { describe, expect, test } from 'bun:test'
import { REDACTED, isSensitiveKey, redactSensitiveKeys, redactUrl, redactedQuery } from './redact'

describe('isSensitiveKey', () => {
  test.each([
    'ticket', 'code', 'state', 'key', 'signature', 'revoke_signature', 'token',
    'access_token', 'X-Api-Key', 'client_secret', 'Authorization', 'password',
  ])('flags %s', (key) => {
    expect(isSensitiveKey(key)).toBe(true)
  })

  test.each(['q', 'lat', 'lng', 'revoke_nonce', 'lang', 'redirect_uri'])('keeps %s', (key) => {
    expect(isSensitiveKey(key)).toBe(false)
  })
})

describe('redactSensitiveKeys', () => {
  test('redacts nested values by key', () => {
    expect(redactSensitiveKeys({ email: 'a@b.c', code: '123456', nested: { password: 'x' } })).toEqual({
      email: 'a@b.c',
      code: REDACTED,
      nested: { password: REDACTED },
    })
  })
})

describe('redactedQuery', () => {
  test('keeps harmless params and redacts the rest', () => {
    const params = new URLSearchParams('ticket=abc&q=coffee&revoke_signature=sig')
    expect(redactedQuery(params)).toEqual({ ticket: REDACTED, q: 'coffee', revoke_signature: REDACTED })
  })
})

describe('redactUrl', () => {
  test('redacts secrets in the query string', () => {
    const redacted = redactUrl('https://api.example.com/route?point=1,2&key=sekrit&code=abc')
    expect(redacted).not.toContain('sekrit')
    expect(redacted).not.toContain('abc')
    expect(redacted).toContain('point=1%2C2')
  })

  test('drops credentials embedded in the URL', () => {
    expect(redactUrl('https://user:pass@example.com/')).toBe('https://example.com/')
  })

  test('hides an unparseable URL entirely', () => {
    expect(redactUrl('not a url key=sekrit')).toBe(REDACTED)
  })
})
