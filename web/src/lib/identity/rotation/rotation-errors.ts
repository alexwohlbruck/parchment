/**
 * Lifecycle events for the UI to render a progress indicator.
 */
export type KeyRotationPhase =
  | { kind: 'starting' }
  | { kind: 'listing-data' }
  | { kind: 'reencrypt-blob'; blobType: string; index: number; total: number }
  | {
      kind: 'reencrypt-collection'
      collectionId: string
      index: number
      total: number
    }
  | {
      kind: 'resealing-slot'
      credentialId: string
      index: number
      total: number
    }
  | { kind: 'confirming-recovery-words' }
  | { kind: 'committing' }
  | { kind: 'storing-seed' }
  | { kind: 'done'; newKmVersion: number }

export class RotationConflictError extends Error {
  constructor() {
    super(
      'Another device rotated your keys first. Sign out and back in so this ' +
        'device picks up the latest keys, then try again if still needed.',
    )
    this.name = 'RotationConflictError'
  }
}

/** Something can't be carried over to the new keys, so nothing was changed. */
export class RotationAbortedError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'RotationAbortedError'
  }
}

export class RotationCancelledError extends Error {
  constructor() {
    super('Rotation cancelled. Your keys were not changed.')
    this.name = 'RotationCancelledError'
  }
}
