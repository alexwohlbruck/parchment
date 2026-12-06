import type { SurfaceCategory } from '@/types/directions.types'

export type SurfaceKind = 'paved' | 'unpaved' | 'unknown'

const KIND: Record<SurfaceCategory, SurfaceKind> = {
  paved_smooth: 'paved',
  paved: 'paved',
  paved_rough: 'paved',
  compacted: 'unpaved',
  gravel: 'unpaved',
  dirt: 'unpaved',
  path: 'unpaved',
  unknown: 'unknown',
}

export interface SurfaceShare {
  kind: SurfaceKind
  /** Metres. */
  distance: number
  /** 0–1 of the route. */
  share: number
}

/** How much of a route is paved, unpaved or of unknown surface; stretches no edge covers count as unknown. */
export function surfaceBreakdown(
  edges: ReadonlyArray<{ startDistance: number; endDistance: number; surface?: SurfaceCategory }>,
  total: number,
): SurfaceShare[] {
  if (total <= 0 || edges.length === 0) return []
  const distance: Record<SurfaceKind, number> = { paved: 0, unpaved: 0, unknown: 0 }
  for (const edge of edges) {
    const span = Math.max(0, Math.min(edge.endDistance, total) - Math.max(edge.startDistance, 0))
    distance[KIND[edge.surface ?? 'unknown'] ?? 'unknown'] += span
  }
  distance.unknown += Math.max(0, total - distance.paved - distance.unpaved - distance.unknown)
  return (['paved', 'unpaved', 'unknown'] as const)
    .map(kind => ({ kind, distance: distance[kind], share: distance[kind] / total }))
    .filter(entry => entry.distance > 0)
}
