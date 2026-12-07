import { ref } from 'vue'
import { defineStore } from 'pinia'
import {
  checkAndPinFriend,
  dropPin,
  getPin,
  markPinVerified,
  PinStoreUnreadableError,
  resetPins,
  rotatePin,
  type PinDecision,
} from '@/lib/identity/key-pinning'
import { canonicalHandle } from '@/lib/identity/handle'
import type { Friendship } from '@/services/friends/friends.service'
import type { AccountScope } from '@/types/account-scope.types'

export type PinStatus = PinDecision | 'unavailable' | 'unreadable'

export interface TrustedFriendKeys {
  signingKey: string
  encryptionKey: string
}

interface PinRecord {
  keys: string
  status: PinStatus
  verified: boolean
}

function keysFingerprint(friend: Friendship): string | null {
  if (!friend.friendSigningKey || !friend.friendEncryptionKey) return null
  return `${friend.friendSigningKey}|${friend.friendEncryptionKey}`
}

/**
 * Trust-on-first-use pins for friends' public keys. Every encrypt-to or
 * verify-from a friend goes through `trustedKeys`, so a key the server
 * swapped in is never used until the user accepts it.
 */
export const useFriendKeyPinsStore = defineStore('friend-key-pins', () => {
  const records = ref<Record<string, PinRecord>>({})
  const isStoreUnreadable = ref(false)

  function noteFailure(err: unknown): PinStatus {
    if (!(err instanceof PinStoreUnreadableError)) return 'unavailable'
    isStoreUnreadable.value = true
    return 'unreadable'
  }

  // Pins live in one encrypted blob, so read-modify-write must not interleave.
  let queue: Promise<unknown> = Promise.resolve()
  function serial<T>(task: () => Promise<T>): Promise<T> {
    const run = queue.then(task, task)
    queue = run.catch(() => {})
    return run
  }

  async function check(friend: Friendship): Promise<PinStatus> {
    const fingerprint = keysFingerprint(friend)
    if (!fingerprint) return 'unavailable'
    const key = canonicalHandle(friend.friendHandle)
    const cached = records.value[key]
    if (cached?.keys === fingerprint && cached.status !== 'unavailable' && cached.status !== 'unreadable') {
      return cached.status
    }

    return serial(async () => {
      let status: PinStatus
      let verified = false
      try {
        const result = await checkAndPinFriend({
          handle: friend.friendHandle,
          signingKey: friend.friendSigningKey!,
          encryptionKey: friend.friendEncryptionKey!,
        })
        status = result.action
        verified = result.pin.verified
      } catch (err) {
        console.warn('[key-pins] could not check pin for', friend.friendHandle, err)
        status = noteFailure(err)
      }
      records.value[key] = { keys: fingerprint, status, verified }
      return status
    })
  }

  /** The friend's keys, or null while they're unpinned-unreadable or changed. */
  async function trustedKeys(friend: Friendship): Promise<TrustedFriendKeys | null> {
    if (!keysFingerprint(friend)) return pinnedKeys(friend.friendHandle)
    const status = await check(friend)
    if (status !== 'pinned' && status !== 'match') return null
    return {
      signingKey: friend.friendSigningKey!,
      encryptionKey: friend.friendEncryptionKey!,
    }
  }

  /** Keys from the encrypted pin store, for a friend known only from the offline list. */
  async function pinnedKeys(handle: string): Promise<TrustedFriendKeys | null> {
    try {
      const pin = await getPin(handle)
      return pin ? { signingKey: pin.signingKey, encryptionKey: pin.encryptionKey } : null
    } catch (err) {
      noteFailure(err)
      return null
    }
  }

  async function checkAll(friends: Friendship[]): Promise<void> {
    for (const friend of friends) await check(friend)
  }

  /** Adopt the friend's current keys after the user compared safety numbers. */
  async function acceptKeys(friend: Friendship): Promise<void> {
    const fingerprint = keysFingerprint(friend)
    if (!fingerprint) return
    await serial(async () => {
      await rotatePin({
        handle: friend.friendHandle,
        signingKey: friend.friendSigningKey!,
        encryptionKey: friend.friendEncryptionKey!,
      })
      await markPinVerified(friend.friendHandle)
      records.value[canonicalHandle(friend.friendHandle)] = {
        keys: fingerprint,
        status: 'match',
        verified: true,
      }
    })
  }

  async function markVerified(friend: Friendship): Promise<void> {
    await serial(async () => {
      if (!(await getPin(friend.friendHandle))) return
      await markPinVerified(friend.friendHandle)
      const record = records.value[canonicalHandle(friend.friendHandle)]
      if (record) record.verified = true
    })
  }

  /** Drop a removed friend's pin, so re-adding them starts fresh. */
  async function forget(handle: string): Promise<void> {
    await serial(async () => {
      try {
        await dropPin(handle)
      } catch (err) {
        noteFailure(err)
      }
      delete records.value[canonicalHandle(handle)]
    })
  }

  /** Read the pin store again, e.g. after the identity was unlocked. */
  async function recheck(friends: Friendship[]): Promise<void> {
    clear()
    await checkAll(friends)
  }

  /** Throw away every pin, readable or not, and pin friends' current keys. */
  async function resetAll(friends: Friendship[]): Promise<void> {
    await serial(async () => resetPins())
    await recheck(friends)
  }

  function statusFor(handle: string): PinRecord | undefined {
    return records.value[canonicalHandle(handle)]
  }

  function clear() {
    records.value = {}
    isStoreUnreadable.value = false
  }

  return {
    records,
    isStoreUnreadable,
    check,
    trustedKeys,
    checkAll,
    acceptKeys,
    markVerified,
    forget,
    recheck,
    resetAll,
    statusFor,
    clear,
  }
})

export const friendKeyPinsAccountScope: AccountScope = {
  storageKeys: ['parchment-friend-pins'],
  storeId: useFriendKeyPinsStore.$id,
  clear: () => useFriendKeyPinsStore().clear(),
}
