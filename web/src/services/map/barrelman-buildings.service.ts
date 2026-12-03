import {
  applyBarrelmanBuildingsReply,
  barrelmanBuildingsConclusive,
  barrelmanBuildingsDecided,
  barrelmanBuildingsTiles,
  startBarrelmanBuildingsFrom,
  type BarrelmanBuildingsReply,
} from '@/lib/map-style/barrelman-buildings'

/** Tile servers already asked, so a style rebuild does not ask again. */
const asked = new Map<string, Promise<BarrelmanBuildingsReply>>()

const REMEMBERED_KEY = 'parchment-barrelman-buildings'

/** The answers previous sessions got, keyed by tile server. */
function remembered(): Record<string, string | null> {
  try {
    const raw = localStorage.getItem(REMEMBERED_KEY)
    const parsed = raw ? JSON.parse(raw) : null
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

/**
 * Start from the answer the last session got from this tile server, or from
 * `assumed` if it has never been asked. Call before the first style is built;
 * the probe then only confirms it.
 */
export function recallBarrelmanBuildings(server: string, assumed: string | null = null): void {
  if (barrelmanBuildingsDecided()) return
  const all = remembered()
  startBarrelmanBuildingsFrom(server in all ? all[server] : assumed)
}

/** Keep this session's answer for the next one. */
export function rememberBarrelmanBuildings(server: string): void {
  if (!barrelmanBuildingsConclusive()) return
  try {
    localStorage.setItem(REMEMBERED_KEY, JSON.stringify({ ...remembered(), [server]: barrelmanBuildingsTiles() }))
  } catch {
    // Storage full or disabled: the next session probes and rebuilds, as before.
  }
}

/** Test seam: forget which tile servers have been asked. */
export function forgetBarrelmanBuildingsProbes(): void {
  asked.clear()
}

/**
 * Ask the tile server for one buildings tile, and remember the answer.
 *
 * Asked at the map's own centre rather than at a fixed tile, so an instance
 * that has the source but has never populated it — the view is created empty
 * and filled out of band — reads as unavailable rather than as an empty map.
 * An empty answer over open water says the same thing, and costs nothing: the
 * basemap has no buildings there either.
 *
 * Resolves to whether the answer changed what the style should do, so a caller
 * can rebuild only when it must.
 */
export async function probeBarrelmanBuildings(
  tileUrl: (z: number, x: number, y: number) => string,
  centre: { lng: number; lat: number },
  /** Which tiles `tileUrl` asks for, remembered on a yes. */
  tiles: string | null = null,
): Promise<boolean> {
  const z = 14
  const n = 2 ** z
  const x = Math.floor(((centre.lng + 180) / 360) * n)
  const lat = (centre.lat * Math.PI) / 180
  const y = Math.floor(
    ((1 - Math.log(Math.tan(lat) + 1 / Math.cos(lat)) / Math.PI) / 2) * n,
  )
  const url = tileUrl(z, x, y)

  let pending = asked.get(url)
  if (!pending) {
    pending = fetch(url)
      // Bytes, not just a status: a source that exists but is empty answers 204
      // or an empty body, and switching to it would trade doubled buildings for
      // none at all.
      .then(async (r): Promise<BarrelmanBuildingsReply> => (!r.ok ? 'no' : (await r.arrayBuffer()).byteLength > 0 ? 'yes' : 'empty'))
      .catch((): BarrelmanBuildingsReply => 'empty')
    asked.set(url, pending)
  }

  return applyBarrelmanBuildingsReply(await pending, tiles)
}
