/** A ribbon vertex this close to a point, degrees, is the same station: about 1.5 km at mid latitudes. */
const NEAR_LNG = 0.02
const NEAR_LAT = 0.015

/** How many of `points` lie on a ribbon feature's geometry. */
export function pointsCovered(feature: any, points: [number, number][]): number {
  if (!points.length) return 0
  const g = feature.geometry
  const parts: any[] = g?.type === 'MultiLineString' ? g.coordinates : [g?.coordinates ?? []]
  let n = 0
  for (const [plng, plat] of points) {
    const near = parts.some(line =>
      line.some(([lng, lat]: [number, number]) => Math.abs(lng - plng) < NEAR_LNG && Math.abs(lat - plat) < NEAR_LAT),
    )
    if (near) n++
  }
  return n
}

export interface RouteTokenCandidate {
  token: string
  exact: boolean
  covered: number
}

/**
 * Every token on `ribbons` that could be `routeId` (the id itself, or a feed-prefixed `fN:id`),
 * scored by how many points along the route's path its ribbons cover.
 */
export function routeTokenCandidates(ribbons: Iterable<any>, routeId: string, along: [number, number][]): RouteTokenCandidate[] {
  const suffix = `:${routeId}`
  const hits = new Map<string, number>()
  const seen = new Map<string, boolean>()
  for (const f of ribbons) {
    for (const token of String(f.properties?.routes ?? '').split(',')) {
      const exact = token === routeId
      if (!exact && !token.endsWith(suffix)) continue
      if (!seen.has(token)) seen.set(token, exact)
      hits.set(token, (hits.get(token) ?? 0) + pointsCovered(f, along))
    }
  }
  return [...seen].map(([token, exact]) => ({ token, exact, covered: hits.get(token) ?? 0 }))
}
