export interface PortolanRouteRef {
  /** The feed's own GTFS route id, with any group prefix stripped. */
  routeId: string
  /** Portolan mode class — narrows a shared id to routes of its kind. */
  mode?: string
  lat: number
  lng: number
  /** Cache identity: same pyramid + same tile id is the same route. */
  key: string
}

/**
 * A group pyramid prefixes every feed after the first, so the 2 is `f3:2`
 * there and plain `2` alone. Only that exact shape is a prefix: a route id
 * with a colon of its own ("SEPTA:BSL") keeps every character.
 */
export function bareRouteId(token: string): string {
  const m = /^f\d+:(.+)$/.exec(token)
  return m ? m[1] : token
}

/** What a clicked caterpillar bullet identifies, or null when the feature
 *  carries no route at all (an older tile, a stray symbol). */
export function routeRefFor(props: any, coords: unknown): PortolanRouteRef | null {
  const token = String(props?.route ?? '')
  if (!token) return null
  const point = Array.isArray(coords) ? coords : null
  const lng = Number(point?.[0])
  const lat = Number(point?.[1])
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) return null
  const mode = props?.mode ? String(props.mode) : undefined
  return {
    routeId: bareRouteId(token),
    mode,
    lat,
    lng,
    key: `${props?._feed ?? ''}|${token}`,
  }
}
