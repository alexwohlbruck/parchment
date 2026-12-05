import type { Friendship } from '@/services/friends/friends.service'

/** A friend as kept offline: their public keys stay out of plain storage, since pinning trusts only the encrypted pin store. */
export function cacheableFriend(friend: Friendship): Friendship {
  return { ...friend, friendSigningKey: null, friendEncryptionKey: null }
}
