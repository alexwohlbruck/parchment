import { isMapLinkHost, isShortLink, parseMapLink, type MapLink } from '../../lib/links/map-link'

const MAX_HOPS = 5
const TIMEOUT_MS = 5_000

/**
 * Reads a Google or Apple Maps link, following a short link's redirects here so no client fetches a third-party page.
 * Only redirects to map hosts are followed. Null when the link names no place.
 */
export async function resolveMapLink(link: string, fetcher: typeof fetch = fetch): Promise<MapLink | null> {
  let url: URL
  try {
    url = new URL(link.trim())
  } catch {
    return null
  }
  for (let hop = 0; hop < MAX_HOPS && isShortLink(url); hop++) {
    const response = await fetcher(url, { method: 'GET', redirect: 'manual', signal: AbortSignal.timeout(TIMEOUT_MS) })
    const location = response.headers.get('location')
    if (!location) return null
    const next = new URL(location, url)
    if (!isMapLinkHost(next.hostname)) return null
    url = next
  }
  return parseMapLink(url.toString())
}
