/** Requests per minute every route allows a client before its own limits apply. */
export const DEFAULT_RATE_LIMITS = {
  /** Data endpoints. */
  api: 600,
  /** Map tiles, which a single pan requests by the dozen. */
  tiles: 3000,
} as const

/**
 * Trip planning, per minute. One search fans out a request per leg and mode,
 * and dragging a route re-plans on every move.
 */
export const DIRECTIONS_RATE_LIMITS = { signedIn: 600, anonymous: 300 } as const
