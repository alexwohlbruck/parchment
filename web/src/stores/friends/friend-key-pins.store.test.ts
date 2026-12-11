import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const pinning = vi.hoisted(() => {
  class PinStoreUnreadableError extends Error {}
  return {
    PinStoreUnreadableError,
    getPin: vi.fn(),
    checkAndPinFriend: vi.fn(),
    dropPin: vi.fn(),
    resetPins: vi.fn(),
  }
})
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

describe('an unreadable pin store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
    pinning.checkAndPinFriend.mockRejectedValue(new pinning.PinStoreUnreadableError())
  })

  it('withholds trust and flags the store', async () => {
    const store = useFriendKeyPinsStore()

    expect(await store.trustedKeys(friend({ sign: 's', enc: 'e' }))).toBeNull()
    expect(store.statusFor('Bob@Peer.test')?.status).toBe('unreadable')
    expect(store.isStoreUnreadable).toBe(true)
  })

  it('reads the store again on every check', async () => {
    const store = useFriendKeyPinsStore()
    await store.check(friend({ sign: 's', enc: 'e' }))
    pinning.checkAndPinFriend.mockResolvedValue({ action: 'match', pin: { verified: false } })

    await store.recheck([friend({ sign: 's', enc: 'e' })])

    expect(store.statusFor('bob@peer.test')?.status).toBe('match')
    expect(store.isStoreUnreadable).toBe(false)
  })

  it('resets only when asked, then pins afresh', async () => {
    const store = useFriendKeyPinsStore()
    await store.check(friend({ sign: 's', enc: 'e' }))
    expect(pinning.resetPins).not.toHaveBeenCalled()
    pinning.checkAndPinFriend.mockResolvedValue({ action: 'pinned', pin: { verified: false } })

    await store.resetAll([friend({ sign: 's', enc: 'e' })])

    expect(pinning.resetPins).toHaveBeenCalledOnce()
    expect(store.statusFor('bob@peer.test')?.status).toBe('pinned')
  })
})

describe('forget', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('drops the pin and its cached status', async () => {
    pinning.checkAndPinFriend.mockResolvedValue({ action: 'pinned', pin: { verified: false } })
    const store = useFriendKeyPinsStore()
    await store.check(friend({ sign: 's', enc: 'e' }))

    await store.forget('Bob@peer.test')

    expect(pinning.dropPin).toHaveBeenCalledWith('Bob@peer.test')
    expect(store.statusFor('bob@peer.test')).toBeUndefined()
  })
})
