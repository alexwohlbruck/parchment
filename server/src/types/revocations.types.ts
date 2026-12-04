export interface PendingRevocationRow {
  id: string
  peerHandle: string
  createdAt: Date
}

/**
 * One fan-out attempt. Caller supplies the client-signed envelope for
 * each peer handle; server wraps in transport auth and forwards.
 *
 * Only rows that actually belong to the caller AND match a handle in
 * `pending_revocations` are sent — the client is not allowed to
 * piggyback this endpoint to send a RELATIONSHIP_REVOKE to an arbitrary
 * peer that wasn't part of the original snapshot.
 *
 * Rows for peers whose delivery SUCCEEDED are deleted. Rows whose
 * delivery FAILED stay in place so a later retry can pick them up.
 * That way a transient outage doesn't silently leak orphans; the user
 * (or a background sweep) can re-run flush until the list is empty.
 */
export interface FlushRequestItem {
  peerHandle: string
  signature: string
  nonce: string
  timestamp: string
  messageVersion?: number
}

export interface FlushResultItem {
  peerHandle: string
  delivered: boolean
  error?: string
}
