import { distanceToLine } from '@/lib/geo/geo-line'

/** Farther than this from every ribbon, metres, a point says nothing about its route. */
const REACH = 1500
/** Ribbons this much farther than the nearest are as near: tiles round their geometry, and tracks run side by side. */
const LEVEL = 50

/** Metres from a point to a ribbon feature's geometry. */
export function distanceToRibbon(feature: any, point: [number, number]): number {
  const g = feature.geometry
  const parts: [number, number][][] = g?.type === 'MultiLineString' ? g.coordinates : [g?.coordinates ?? []]
  return Math.min(...parts.map(part => distanceToLine(part, point)))
}

export interface RouteTokenCandidate {
  token: string
  exact: boolean
  covered: number
}

/**
 * Every token on `ribbons` that could be `routeId` (the id itself, or a feed-prefixed `fN:id`),
 * scored by how many points along the route's path have its ribbons nearest. Nearest, and once
 * a point, so a line in many pieces close by does not outscore the one the points lie on.
 */
export function routeTokenCandidates(ribbons: Iterable<any>, routeId: string, along: [number, number][]): RouteTokenCandidate[] {
  const suffix = `:${routeId}`
  const nearest = new Map<string, number[]>()
  for (const f of ribbons) {
    const tokens = String(f.properties?.routes ?? '').split(',').filter(t => t === routeId || t.endsWith(suffix))
    if (!tokens.length) continue
    const distances = along.map(point => distanceToRibbon(f, point))
    for (const token of tokens) {
      const known = nearest.get(token)
      nearest.set(token, known ? known.map((d, i) => Math.min(d, distances[i])) : distances)
    }
  }
  const best = along.map((_, i) => Math.min(REACH, ...[...nearest.values()].map(d => d[i])))
  return [...nearest].map(([token, distances]) => ({
    token,
    exact: token === routeId,
    covered: distances.filter((d, i) => d <= REACH && d <= best[i] + LEVEL).length,
  }))
}
