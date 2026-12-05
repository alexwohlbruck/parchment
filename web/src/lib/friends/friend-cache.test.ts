import { describe, expect, it } from 'vitest'
import { cacheableFriend } from './friend-cache'

describe('cacheableFriend', () => {
  it('keeps what the list shows and drops the public keys', () => {
    const friend = {
      id: 'f1',
      userId: 'u1',
      friendHandle: 'bob@peer.test',
      friendSigningKey: 'sign',
      friendEncryptionKey: 'enc',
      friendName: 'Bob',
      friendPicture: null,
      status: 'accepted' as const,
      establishedAt: null,
      createdAt: '2026-01-01T00:00:00Z',
    }

    expect(cacheableFriend(friend)).toEqual({ ...friend, friendSigningKey: null, friendEncryptionKey: null })
    expect(friend.friendSigningKey).toBe('sign')
  })
})
