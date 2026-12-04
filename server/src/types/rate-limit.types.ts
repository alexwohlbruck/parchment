/** Requests per minute every route allows a client before its own limits apply. */
export const DEFAULT_RATE_LIMITS = {
  /** Data endpoints. */
  api: 600,
  /** Map tiles, which a single pan requests by the dozen. */
  tiles: 3000,
} as const
