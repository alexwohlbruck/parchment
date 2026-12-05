import { describe, expect, test } from 'bun:test'
import { parseTransports, serializeTransports } from './passkey-transports'

describe('passkey transports', () => {
  test('round-trips a list', () => {
    const stored = serializeTransports(['internal', 'hybrid'])
    expect(stored).toBe('internal,hybrid')
    expect(parseTransports(stored)).toEqual(['internal', 'hybrid'])
  })

  test('stores an empty string when the client sends none', () => {
    expect(serializeTransports(undefined)).toBe('')
    expect(serializeTransports([])).toBe('')
  })

  test('reads an empty column as no transports', () => {
    expect(parseTransports('')).toEqual([])
  })
})
