/** Response header the service worker stamps a cached tile with: when it was fetched, epoch ms. */
export const CACHED_AT_HEADER = 'x-parchment-cached-at'
/** A cached tile this recent is drawn without asking the network again. */
export const TILE_FRESH_MS = 6 * 60 * 60 * 1000

export function isFreshTile(cachedAt: string | null, now: number): boolean {
  const at = Number(cachedAt)
  return !!cachedAt && Number.isFinite(at) && now - at >= 0 && now - at < TILE_FRESH_MS
}

/** A copy of `response` stamped with when it was fetched. */
export function stampCachedAt(response: Response, now: number): Response {
  const headers = new Headers(response.headers)
  headers.set(CACHED_AT_HEADER, String(now))
  return new Response(response.body, { status: response.status, statusText: response.statusText, headers })
}
