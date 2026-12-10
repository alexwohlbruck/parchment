export type BroadcastItem = {
  forFriendHandle: string
  encryptedLocation: string
  nonce: string
  /** The request this item answers; required while the sender shares on request only. */
  requestId?: string
}

export type BroadcastResult =
  | { friendHandle: string; stored: true }
  | {
      friendHandle: string
      stored: false
      reason:
        | 'not-a-friend'
        | 'not-enabled'
        | 'expired'
        | 'replayed'
        | 'not-primary'
        | 'on-request'
        | 'error'
    }
