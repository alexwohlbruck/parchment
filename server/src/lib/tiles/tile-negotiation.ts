/**
 * A validator for a tile body, so an expired copy revalidates with a 304.
 * Weak because the bytes are the gzipped form of the same tile.
 */
export function tileEtag(body: ArrayBuffer): string {
  return `W/"${Bun.hash(body).toString(36)}"`
}

/** Whether an If-None-Match header names this ETag (or `*`). */
export function etagMatches(ifNoneMatch: string | undefined, etag: string): boolean {
  if (!ifNoneMatch) return false
  const bare = etag.replace(/^W\//, '')
  return ifNoneMatch
    .split(',')
    .map((tag) => tag.trim())
    .some((tag) => tag === '*' || tag.replace(/^W\//, '') === bare)
}

/** Whether the caller can read gzip. `gzip;q=0` means it cannot; mirrors barrelman's own check. */
export function acceptsGzip(header: string | undefined | null): boolean {
  if (!header) return false
  return header
    .split(',')
    .map((token) => token.trim().toLowerCase())
    .some((token) => {
      const [name, ...params] = token.split(';').map((part) => part.trim())
      if (name !== 'gzip' && name !== '*') return false
      return !params.some((param) => param.replace(/\s/g, '') === 'q=0')
    })
}
