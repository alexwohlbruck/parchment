/** What a Google Maps link says about a place: its customer id, or a spot when it's a dropped pin. */
export interface GoogleMapsLink {
  cid?: string
  lat?: number
  lng?: number
}

const FEATURE_ID = /!1s0x[0-9a-f]+:(0x[0-9a-f]+)/i
const COORDINATE_PAIR = /^(-?\d{1,2}(?:\.\d+)?),\s*(-?\d{1,3}(?:\.\d+)?)$/

function coordinates(text: string | null): Pick<GoogleMapsLink, 'lat' | 'lng'> {
  const match = text?.trim().match(COORDINATE_PAIR)
  if (!match) return {}
  const lat = Number(match[1])
  const lng = Number(match[2])
  return Math.abs(lat) <= 90 && Math.abs(lng) <= 180 ? { lat, lng } : {}
}

/**
 * Reads the links Google puts in Takeout: `/maps/place/<name>/data=…!1s0x…:0x…`
 * whose second half is the cid in hex, `?cid=…`, and `/maps/search/<lat>,<lng>`
 * for dropped pins.
 */
export function readGoogleMapsUrl(url: string): GoogleMapsLink {
  let parsed: URL
  try {
    parsed = new URL(url)
  } catch {
    return {}
  }
  const cid = parsed.searchParams.get('cid')
  if (cid && /^\d+$/.test(cid)) return { cid }

  const path = decodeURIComponent(parsed.pathname)
  const feature = path.match(FEATURE_ID)
  if (feature) return { cid: BigInt(feature[1]).toString() }

  const search = path.match(/\/maps\/search\/([^/]+)/)
  return coordinates(search?.[1] ?? parsed.searchParams.get('q') ?? parsed.searchParams.get('query'))
}

/** Google names a dropped pin after its coordinates, which is no place a mapper could add. */
export function isCoordinateName(name: string): boolean {
  return COORDINATE_PAIR.test(name.trim())
}
