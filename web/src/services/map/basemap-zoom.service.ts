import {
  applyBasemapMaxzoom,
  isBasemapMaxzoom,
  startBasemapMaxzoomFrom,
} from '@/lib/map-style/basemap-zoom'

const REMEMBERED_KEY = 'parchment-basemap-maxzoom'

let recalled = false

/** Tile servers already asked, so a style rebuild does not ask again. */
const asked = new Map<string, Promise<boolean>>()

function remembered(): Record<string, number> {
  try {
    const raw = localStorage.getItem(REMEMBERED_KEY)
    const parsed = raw ? JSON.parse(raw) : null
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

function remember(server: string, value: number | null) {
  try {
    const all = remembered()
    if (value === null) delete all[server]
    else all[server] = value
    localStorage.setItem(REMEMBERED_KEY, JSON.stringify(all))
  } catch {
    // Storage full or disabled: every session starts at the default depth.
  }
}

/** Start from the depth the last session saw from this tile server. Call before the first style is built. */
export function recallBasemapMaxzoom(server: string): void {
  if (recalled) return
  recalled = true
  startBasemapMaxzoomFrom(remembered()[server])
}

/**
 * Read the basemap's TileJSON and remember its maxzoom for the next session.
 * Resolves to true when the style has to be rebuilt now.
 */
export function probeBasemapMaxzoom(server: string, fetchJson: typeof fetch = fetch): Promise<boolean> {
  const pending = asked.get(server)
  if (pending) return pending
  const probe = (async () => {
    let response: Response
    try {
      response = await fetchJson(`${server}/basemap.json`)
    } catch {
      return false // Offline or unreachable: says nothing about the server.
    }
    // No TileJSON: the next session starts at the default, which any server has.
    if (response.status === 404) {
      remember(server, null)
      return false
    }
    if (!response.ok) return false
    let answer: unknown
    try {
      answer = (await response.json())?.maxzoom
    } catch {
      return false
    }
    if (!isBasemapMaxzoom(answer)) return false
    remember(server, answer)
    return applyBasemapMaxzoom(answer)
  })()
  asked.set(server, probe)
  return probe
}

/** Test seam: a new session, with nothing recalled or asked. */
export function forgetBasemapMaxzoomProbes(): void {
  recalled = false
  asked.clear()
  startBasemapMaxzoomFrom(undefined)
}
