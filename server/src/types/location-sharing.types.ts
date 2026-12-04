export type BroadcastItem = {
  forFriendHandle: string
  encryptedLocation: string
  nonce: string
}

export type BroadcastResult =
  | { friendHandle: string; stored: true }
  | {
      friendHandle: string
      stored: false
      reason: 'not-a-friend' | 'not-enabled' | 'expired' | 'replayed' | 'error'
    }
