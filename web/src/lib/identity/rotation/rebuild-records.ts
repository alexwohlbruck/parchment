import { PERSONAL_KEY_CONTEXT } from '@/lib/identity/key-derivation'
import { type AAD } from '@/lib/identity/crypto-envelope'
import {
  encryptCollectionMetadata,
  decryptCollectionMetadata,
} from '@/lib/identity/library-crypto'
import { RotationAbortedError } from '@/lib/identity/rotation/rotation-errors'
import { translate } from '@/lib/i18n'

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

export type UnreadableRecord = 'collection' | 'savedPlace' | 'route' | 'canvas' | 'trip' | 'blob'

export function unreadable(record: UnreadableRecord, params?: { type: string }): RotationAbortedError {
  const what = translate(`friends.rotateKeys.errors.records.${record}`, params ?? {})
  return new RotationAbortedError(translate('friends.rotateKeys.errors.unreadable', { what }))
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
    throw unreadable('collection')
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
  label: 'route' | 'canvas' | 'trip',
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
    throw unreadable(label)
  }
}
