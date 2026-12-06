import { describe, test, expect } from 'vitest'
import { rebuildSealedRecord, unreadable } from '@/lib/identity/rotation/rebuild-records'

describe('unreadable', () => {
  test('names the record it could not read', () => {
    expect(unreadable('blob', { type: 'recents' }).message).toMatch(/^Couldn't read your recents data with/)
  })

  test('aborts a sealed record that will not open', () => {
    const failing = () => {
      throw new Error('bad envelope')
    }
    expect(() =>
      rebuildSealedRecord({ id: 'r1', metadataEncrypted: 'x' }, 'route', { metadata: failing, body: failing }),
    ).toThrow(/^Couldn't read a route with/)
  })
})
