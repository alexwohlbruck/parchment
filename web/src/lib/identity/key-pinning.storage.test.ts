import { describe, test, expect, vi, beforeEach } from 'vitest'

let currentSeed: Uint8Array | null = null
vi.mock('./key-storage', () => ({ getSeed: async () => currentSeed }))

const {
  checkAndPinFriend,
  dropPin,
  getPin,
  keepPinsAcrossSeedChange,
  markPinVerified,
  normalizePins,
  PinStoreUnreadableError,
  resetPins,
  rotatePin,
} = await import('./key-pinning')

const STORAGE_KEY = 'parchment-friend-pins'
const seed = (byte: number) => new Uint8Array(32).fill(byte)
const bob = { handle: 'bob@peer.test', signingKey: 'sig-b', encryptionKey: 'enc-b' }

beforeEach(() => {
  resetPins()
  currentSeed = seed(1)
})

describe('keepPinsAcrossSeedChange', () => {
  test('pins stay readable under the new seed', async () => {
    await checkAndPinFriend(bob)
    await keepPinsAcrossSeedChange(async () => {
      currentSeed = seed(2)
    })
    expect((await getPin(bob.handle))?.signingKey).toBe('sig-b')
  })

  test('leaves a store it cannot read sealed as it was', async () => {
    await checkAndPinFriend(bob)
    const sealed = localStorage.getItem(STORAGE_KEY)
    currentSeed = seed(3)
    await keepPinsAcrossSeedChange(async () => {
      currentSeed = seed(2)
    })
    expect(localStorage.getItem(STORAGE_KEY)).toBe(sealed)
  })
})

describe('a pin store that will not open', () => {
  beforeEach(async () => {
    await checkAndPinFriend(bob)
    currentSeed = seed(2)
  })

  test('is an error, not an empty store', async () => {
    await expect(getPin(bob.handle)).rejects.toBeInstanceOf(PinStoreUnreadableError)
  })

  test('never pins new keys or overwrites the saved ones', async () => {
    const sealed = localStorage.getItem(STORAGE_KEY)
    const mallory = { ...bob, signingKey: 'sig-m', encryptionKey: 'enc-m' }

    await expect(checkAndPinFriend(mallory)).rejects.toBeInstanceOf(PinStoreUnreadableError)
    await expect(rotatePin(mallory)).rejects.toBeInstanceOf(PinStoreUnreadableError)
    await expect(markPinVerified(bob.handle)).rejects.toBeInstanceOf(PinStoreUnreadableError)
    await expect(dropPin(bob.handle)).rejects.toBeInstanceOf(PinStoreUnreadableError)

    expect(localStorage.getItem(STORAGE_KEY)).toBe(sealed)
    currentSeed = seed(1)
    expect((await getPin(bob.handle))?.signingKey).toBe('sig-b')
  })

  test('opens again once the right seed is back', async () => {
    currentSeed = seed(1)
    expect(await checkAndPinFriend(bob)).toMatchObject({ action: 'match' })
  })

  test('can be reset on purpose', async () => {
    resetPins()
    expect(await checkAndPinFriend(bob)).toMatchObject({ action: 'pinned' })
  })
})

describe('handles', () => {
  test('match whatever their case', async () => {
    await checkAndPinFriend(bob)
    const changed = { ...bob, handle: 'Bob@Peer.test', signingKey: 'sig-x' }
    expect(await checkAndPinFriend(changed)).toMatchObject({ action: 'mismatch' })
    expect((await getPin('BOB@PEER.TEST'))?.signingKey).toBe('sig-b')
  })

  test('removing a friend drops their pin', async () => {
    await checkAndPinFriend(bob)
    await dropPin('Bob@peer.test')
    expect(await getPin(bob.handle)).toBeNull()
  })
})

describe('normalizePins', () => {
  const pin = (handle: string, signingKey: string, firstSeenAt: number, verified = false) => ({
    handle,
    signingKey,
    encryptionKey: 'enc',
    firstSeenAt,
    verified,
  })

  test('keys pins by lowercased handle, keeping the oldest on a clash', () => {
    const pins = normalizePins({
      'Bob@peer.test': pin('Bob@peer.test', 'new', 2),
      'bob@peer.test': pin('bob@peer.test', 'old', 1),
    })
    expect(Object.keys(pins)).toEqual(['bob@peer.test'])
    expect(pins['bob@peer.test'].signingKey).toBe('old')
  })

  test('keeps a verification only for the same keys', () => {
    const same = normalizePins({
      a: pin('Bob@peer.test', 'k', 1),
      b: pin('bob@peer.test', 'k', 2, true),
    })
    const other = normalizePins({
      a: pin('Bob@peer.test', 'k', 1),
      b: pin('bob@peer.test', 'x', 2, true),
    })
    expect(same['bob@peer.test'].verified).toBe(true)
    expect(other['bob@peer.test'].verified).toBe(false)
  })
})
