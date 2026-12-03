import type { ShareRole } from '../schema/shares.schema'

export type ResourceType = 'collection' | 'route' | 'map' | 'layer'

export interface CreateShareParams {
  userId: string
  recipientHandle: string
  resourceType: ResourceType
  resourceId: string
  encryptedData?: string
  nonce?: string
  role?: ShareRole
  /**
   * Envelope the client signed over to authorize a cross-server delivery.
   * All three fields must be present together — they match the v2 canonical
   * envelope the remote peer will verify. Unused on same-server shares.
   */
  federationSignature?: string
  federationNonce?: string
  federationTimestamp?: string
}

// ============================================================================
// Outgoing Shares (from local user)
// ============================================================================
