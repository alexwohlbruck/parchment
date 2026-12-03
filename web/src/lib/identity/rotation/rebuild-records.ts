import { PERSONAL_KEY_CONTEXT } from '@/lib/identity/key-derivation'
import { type AAD } from '@/lib/identity/crypto-envelope'
import {
  encryptCollectionMetadata,
  decryptCollectionMetadata,
} from '@/lib/identity/library-crypto'
import { RotationAbortedError } from '@/lib/identity/rotation/rotation-errors'

export interface ServerCollection {
  id: string
  scheme: 'server-key' | 'user-e2ee'
  metadataEncrypted: string | null
  metadataKeyVersion: number
}

export interface ServerSealedRecord {
  id: string
  metadataEncrypted?: string | null
  bodyEncrypted?: string | null
}

export interface PreparedEnvelope {
  id: string
  encryptedData: string
  nonce: string
}

export interface PreparedCollection {
  id: string
  metadataEncrypted?: string
  points?: Array<{ id: string; encryptedData: string }>
}

export function personalBlobAad(userId: string, blobType: string): AAD {
  return {
    userId,
    recordType: 'personal-blob',
    recordId: blobType,
    keyContext: PERSONAL_KEY_CONTEXT,
  }
}

export function unreadable(what: string): RotationAbortedError {
  return new RotationAbortedError(
    `Couldn't read ${what} with your current keys, so nothing was changed. Sign out and back in on this device, then try again.`,
  )
}

export function rebuildCollectionMetadata(params: {
  userId: string
  collectionId: string
  oldEnvelope: string
  keyVersion: number
  oldSeed: Uint8Array
  newSeed: Uint8Array
}): string {
  let metadata
  try {
    metadata = decryptCollectionMetadata({
      envelope: params.oldEnvelope,
      source: { seed: params.oldSeed },
      userId: params.userId,
      collectionId: params.collectionId,
      keyVersion: params.keyVersion,
    })
  } catch {
    throw unreadable('a collection')
  }
  return encryptCollectionMetadata({
    metadata,
    source: { seed: params.newSeed },
    userId: params.userId,
    collectionId: params.collectionId,
    keyVersion: params.keyVersion,
  })
}

/** Re-encrypt a route's, canvas's or trip's sealed fields; empty when it has none. */
export function rebuildSealedRecord(
  record: ServerSealedRecord,
  label: string,
  reencrypt: Record<'metadata' | 'body', (envelope: string) => string>,
): Array<{ id: string; metadataEncrypted?: string; bodyEncrypted?: string }> {
  if (!record.metadataEncrypted && !record.bodyEncrypted) return []
  try {
    return [
      {
        id: record.id,
        ...(record.metadataEncrypted && {
          metadataEncrypted: reencrypt.metadata(record.metadataEncrypted),
        }),
        ...(record.bodyEncrypted && {
          bodyEncrypted: reencrypt.body(record.bodyEncrypted),
        }),
      },
    ]
  } catch {
    throw unreadable(`a ${label}`)
  }
}
