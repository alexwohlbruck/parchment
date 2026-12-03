import { useFriendsStore } from '@/stores/friends/friends.store'
import { useFriendKeyPinsStore } from '@/stores/friends/friend-key-pins.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import type { Collection } from '@/types/library.types'
import { api } from '@/lib/api'
import { getSeed } from '@/lib/identity/key-storage'
import {
  collectionMetadataOf,
  decryptCollectionMetadata,
  type CollectionKeySource,
} from '@/lib/identity/library-crypto'
import {
  deriveCollectionKey,
  importPublicKey,
} from '@/lib/identity/federation-crypto'
import { openCollectionShare } from '@/lib/identity/collection-share'
import { useCollectionKeysStore } from '@/stores/library/collection-keys.store'
import { useAuthStore } from '@/stores/auth.store'
import { stampMetadata } from '@/lib/library/display-metadata'

/**
 * A user-e2ee collection this device can't open is locked. A server-key row
 * whose legacy envelope won't open just has no name; its places are readable.
 */
function markUnreadable(collection: Collection) {
  collection.locked = collection.scheme === 'user-e2ee'
}

/** Store a decrypted legacy envelope's metadata in the clear, dropping it. */
async function moveMetadataToCleartext(collection: Collection) {
  try {
    await api.put(`/library/collections/${collection.id}`, {
      ...collectionMetadataOf(collection),
      name: collection.name ?? '',
    })
    collection.metadataEncrypted = null
  } catch (err) {
    console.warn(
      '[collections] failed to move metadata to cleartext',
      collection.id,
      err,
    )
  }
}

function isOwnCollection(collection: Collection): boolean {
  return collection.userId === useAuthStore().me?.id
}

/**
 * Open the envelope a collection's owner sealed for this user and keep the
 * key it carries. A new key version drops places decrypted under the old one.
 */
async function openShareEnvelope(collection: Collection) {
  if (!collection.shareEnvelope || !collection.senderHandle) return
  const sender = useFriendsStore().friends.find(
    f => f.friendHandle === collection.senderHandle,
  )
  const recipientPrivateKey = useIdentityStore().encryptionPrivateKey
  if (!sender?.friendEncryptionKey || !recipientPrivateKey) return
  const trusted = await useFriendKeyPinsStore().trustedKeys(sender)
  if (!trusted) return
  try {
    const share = openCollectionShare({
      envelope: collection.shareEnvelope,
      recipientPrivateKey,
      senderPublicKey: importPublicKey(trusted.encryptionKey),
    })
    if (!share.key || share.collectionId !== collection.id) return
    const keysStore = useCollectionKeysStore()
    const version = share.keyVersion ?? 1
    if (keysStore.get(collection.id)?.version !== version) {
      useEncryptedPointsStore().clearCollection(collection.id)
    }
    keysStore.set(collection.id, { key: share.key, version })
  } catch (err) {
    console.warn(
      '[collections] could not open share envelope for',
      collection.id,
      err,
    )
  }
}

/** How this device reaches a collection's current key, or null when it can't. */
export async function collectionKeySource(
  collection: Collection,
): Promise<CollectionKeySource | null> {
  if (isOwnCollection(collection)) {
    const seed = await getSeed()
    return seed ? { seed } : null
  }
  const shared = useCollectionKeysStore().get(collection.id)
  return shared && shared.version === (collection.metadataKeyVersion ?? 1)
    ? { key: shared.key }
    : null
}

/** The current key itself, for sealing it into a friend's share envelope. */
export async function collectionKey(
  collection: Collection,
): Promise<Uint8Array | null> {
  const source = await collectionKeySource(collection)
  if (!source) return null
  return 'key' in source
    ? source.key
    : deriveCollectionKey(
        source.seed,
        collection.id,
        collection.metadataKeyVersion ?? 1,
      )
}

/**
 * Fill in a collection's display metadata. Mutates and returns `collection`.
 * Server-key rows arrive with it in the clear; a private collection's is
 * sealed with the collection key, which owner and recipients both reach.
 */
export async function hydrateDecryptedMetadata<T extends Collection>(
  collection: T,
): Promise<T> {
  collection.locked = false
  if (!isOwnCollection(collection)) await openShareEnvelope(collection)

  const source = await collectionKeySource(collection)
  if (!collection.metadataEncrypted) {
    if (collection.scheme === 'user-e2ee' && !source) collection.locked = true
    return collection
  }

  try {
    if (!source) throw new Error('No key to this collection on this device')
    stampMetadata(
      collection,
      decryptCollectionMetadata({
        envelope: collection.metadataEncrypted,
        source,
        userId: collection.userId,
        collectionId: collection.id,
        keyVersion: collection.metadataKeyVersion,
      }),
    )
  } catch {
    markUnreadable(collection)
    return collection
  }
  if (collection.scheme === 'server-key' && isOwnCollection(collection)) {
    void moveMetadataToCleartext(collection)
  }
  return collection
}

/** The server creates a starter collection it can't name in the user's language. */
export function isUnnamedStarter(collection: Collection): boolean {
  return (
    collection.role === 'owner' &&
    collection.scheme === 'server-key' &&
    !collection.metadataEncrypted &&
    collection.name == null
  )
}
