import type { collections } from '../schema/library.schema'
import type { routes } from '../schema/routes.schema'
import type { canvases } from '../schema/canvases.schema'
import type { shares, incomingShares } from '../schema/shares.schema'

export interface RotationBlob {
  blobType: string
  encryptedBlob: string
}

export interface RotationCollection {
  id: string
  metadataEncrypted?: string
  /** A private collection's points, re-sealed under the new seed's key. */
  points?: Array<{ id: string; encryptedData: string }>
}

export interface RotationRecord {
  id: string
  metadataEncrypted?: string
  bodyEncrypted?: string
}

export interface RotationEnvelope {
  id: string
  encryptedData: string
  nonce: string
}

export interface RotationFriendPin {
  friendHandle: string
  encryptedPin: string
  nonce: string
}

export interface RotationSlot {
  credentialId: string
  wrappedKm: string
  wrapAlgo?: string
  slotSignature: string
}

export interface CommitRotationParams {
  userId: string
  expectedCurrent: number
  signingKey: string
  encryptionKey: string
  blobs?: RotationBlob[]
  collections?: RotationCollection[]
  routes?: RotationRecord[]
  canvases?: RotationRecord[]
  trips?: RotationRecord[]
  /** Outgoing share envelopes, re-sealed with the new encryption key. */
  shares?: RotationEnvelope[]
  /** Envelopes shared with this user, re-sealed with the new encryption key. */
  incomingShares?: RotationEnvelope[]
  friendPins?: RotationFriendPin[]
  slots?: RotationSlot[]
  /** The user saw and confirmed the new recovery key. */
  recoveryKeyConfirmed?: boolean
}
