/**
 * Whether the RFC 3339 `incoming` nonce is strictly newer than `existing`.
 * Malformed values fall back to string order, which refuses conservatively.
 */
export function isNonceNewer(incoming: string, existing: string): boolean {
  const a = Date.parse(incoming)
  const b = Date.parse(existing)
  if (Number.isFinite(a) && Number.isFinite(b)) return a > b
  return incoming > existing
}
