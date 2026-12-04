import { collections } from '../../schema/library.schema'
import { shares } from '../../schema/shares.schema'
import { Collection } from '../../types/library.types'
import type { CollectionScheme } from '../../schema/library.schema'

/**
 * Thrown when a write would store cleartext metadata on a user-e2ee
 * collection. Controllers map this to 400.
 */
export class PlaintextMetadataOnE2eeError extends Error {
  constructor() {
    super('Metadata on a user-e2ee collection must be encrypted')
    this.name = 'PlaintextMetadataOnE2eeError'
  }
}

/**
 * Thrown when a scheme change omits the metadata its target scheme stores.
 * Controllers map this to 400.
 */
export class SchemeChangeMetadataError extends Error {
  constructor(scheme: CollectionScheme) {
    super(
      scheme === 'user-e2ee'
        ? 'Switching to user-e2ee requires newMetadataEncrypted'
        : 'Switching to server-key requires cleartext metadata',
    )
    this.name = 'SchemeChangeMetadataError'
  }
}

/**
 * Thrown when the caller's metadataKeyVersion doesn't move forward (would
 * cause rotation to silently no-op). Controllers map this to 400.
 */
export class RotationVersionError extends Error {
  constructor(current: number, proposed: number) {
    super(
      `New metadataKeyVersion ${proposed} must be greater than current ${current}`,
    )
    this.name = 'RotationVersionError'
  }
}

/**
 * Thrown when a rotation bundle no longer matches the stored collection: a
 * point or a share was added or removed after the client staged it.
 * Controllers map this to 409; the client refetches and rebuilds.
 */
export class RotationStaleError extends Error {
  constructor(what: 'points' | 'shares') {
    super(`Collection ${what} changed since the rotation was prepared`)
    this.name = 'RotationStaleError'
  }
}

/**
 * Thrown when the caller requests a no-op scheme change (current scheme
 * equals target). Maps to 400.
 */
export class SchemeAlreadySetError extends Error {
  constructor(scheme: 'server-key' | 'user-e2ee') {
    super(`Collection scheme is already ${scheme}`)
    this.name = 'SchemeAlreadySetError'
  }
}

/**
 * Thrown when the CAS check on `updated_at` fails during a scheme switch.
 * Controllers map this to 409 Conflict — the client should refetch and
 * rebuild its rotation bundle before retrying.
 */
export class CollectionVersionConflictError extends Error {
  constructor(current: Date, expected: string) {
    super(
      `Collection has been modified since ${expected} (current updated_at: ${current.toISOString()})`,
    )
    this.name = 'CollectionVersionConflictError'
  }
}

/**
 * Thrown when a public-link operation is attempted on a user-e2ee
 * collection. Controllers map this to 400.
 */
export class PublicLinkNotAllowedOnE2eeError extends Error {
  constructor() {
    super('Public links are only allowed on server-key collections')
    this.name = 'PublicLinkNotAllowedOnE2eeError'
  }
}
