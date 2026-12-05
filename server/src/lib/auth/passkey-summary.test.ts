import { describe, expect, test } from 'bun:test'
import { toPasskeySummary } from './passkey-summary'

describe('toPasskeySummary', () => {
  test('drops the public key, counter, transports and owner', () => {
    const createdAt = new Date('2026-01-01')
    expect(
      toPasskeySummary({
        id: 'cred-1',
        name: 'iCloud Keychain',
        publicKey: 'pQECAyYgASFYIA',
        userId: 'u1',
        counter: 7,
        deviceType: 'multiDevice',
        backedUp: true,
        transports: 'internal,hybrid',
        createdAt,
      }),
    ).toEqual({ id: 'cred-1', name: 'iCloud Keychain', deviceType: 'multiDevice', backedUp: true, createdAt })
  })
})
