export type FederationMessageType =
  | 'FRIEND_INVITE'
  | 'FRIEND_ACCEPT'
  | 'FRIEND_REJECT'
  | 'LOCATION_UPDATE'
  | 'LOCATION_REQUEST'
  | 'RESOURCE_SHARE'
  | 'RELATIONSHIP_REVOKE'
  | 'REALTIME_EVENT'

/**
 * v2 federation message envelope. Every field except `signature` is covered
 * by the sending user's Ed25519 signature (see buildClientSignableV2).
 */
export interface FederationMessage {
  protocol_version: number
  message_type: FederationMessageType
  message_version: number
  nonce: string
  timestamp: string
  from: string
  to: string
  signature: string
  payload: Record<string, unknown>
}

export interface RemoteUserInfo {
  handle: string
  signingKey: string
  encryptionKey: string
  inbox: string
  name?: string
  picture?: string
}

// ============================================================================
// Server Identity
// ============================================================================

export interface FederationResult {
  success: boolean
  error?: string
}
