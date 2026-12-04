import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const pinning = vi.hoisted(() => ({
  getPin: vi.fn(),
  checkAndPinFriend: vi.fn(),
}))
vi.mock('@/lib/identity/key-pinning', () => ({
  ...pinning,
  markPinVerified: vi.fn(),
  rotatePin: vi.fn(),
}))

import { useFriendKeyPinsStore } from './friend-key-pins.store'

const friend = (keys: { sign: string | null; enc: string | null }) => ({
  id: 'f1',
  userId: 'u1',
  friendHandle: 'bob@peer.test',
  friendSigningKey: keys.sign,
  friendEncryptionKey: keys.enc,
  friendName: 'Bob',
  friendPicture: null,
  status: 'accepted' as const,
  establishedAt: null,
  createdAt: '2026-01-01T00:00:00Z',
})

describe('trustedKeys', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('reads the pinned keys for a friend known only from the offline list', async () => {
    pinning.getPin.mockResolvedValue({ handle: 'bob@peer.test', signingKey: 'ps', encryptionKey: 'pe' })

    const keys = await useFriendKeyPinsStore().trustedKeys(friend({ sign: null, enc: null }))

    expect(keys).toEqual({ signingKey: 'ps', encryptionKey: 'pe' })
    expect(pinning.checkAndPinFriend).not.toHaveBeenCalled()
  })

  it('has nothing to offer without keys or a pin', async () => {
    pinning.getPin.mockResolvedValue(null)

    expect(await useFriendKeyPinsStore().trustedKeys(friend({ sign: null, enc: null }))).toBeNull()
  })

  it('still checks keys the server sent against the pin', async () => {
    pinning.checkAndPinFriend.mockResolvedValue({ action: 'mismatch', pin: { verified: false } })

    expect(await useFriendKeyPinsStore().trustedKeys(friend({ sign: 's', enc: 'e' }))).toBeNull()
  })
})
