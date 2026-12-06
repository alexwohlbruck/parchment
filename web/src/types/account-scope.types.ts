/** What a module keeps for the signed-in account, wiped together at sign-out. */
export interface AccountScope {
  /** localStorage keys holding this account's data. */
  storageKeys?: readonly string[]
  /** The Pinia store whose memory `clear` resets; skipped when it was never created. */
  storeId?: string
  clear?: () => void
}
