import type { ImportList, ImportStatus, ResolvedCandidate } from './import.types'

export type ResolvedByKey = Record<string, ResolvedCandidate>

export interface ListCounts {
  total: number
  found: number
  guessed: number
  missing: number
}

export function countList(list: ImportList, resolved: ResolvedByKey): ListCounts {
  const counts: ListCounts = { total: list.entries.length, found: 0, guessed: 0, missing: 0 }
  for (const entry of list.entries) {
    const status: ImportStatus = resolved[entry.key]?.status ?? 'missing'
    if (status === 'guessed') counts.guessed++
    else if (status === 'missing') counts.missing++
    else counts.found++
  }
  return counts
}

/** The middle of the places already placed among these entries, to steer name searches for the rest. */
export function placedCenter(entries: ImportList['entries'], resolved: ResolvedByKey): { lat: number; lng: number } | undefined {
  const points = entries.flatMap(entry => {
    const place = resolved[entry.key]?.place
    return place && resolved[entry.key].status !== 'guessed' ? [place] : []
  })
  if (points.length === 0) return undefined
  return {
    lat: points.reduce((sum, p) => sum + p.lat, 0) / points.length,
    lng: points.reduce((sum, p) => sum + p.lng, 0) / points.length,
  }
}

/** Lists with coordinates first, so every later list has somewhere to search near. */
export function listOrder(lists: ImportList[]): ImportList[] {
  const placed = (list: ImportList) => list.entries.filter(entry => entry.lat != null).length / (list.entries.length || 1)
  return [...lists].sort((a, b) => placed(b) - placed(a))
}

/** Entries that still need the server, those with coordinates first so they can steer the rest. */
export function resolveOrder(list: ImportList): ImportList['entries'] {
  const located = list.entries.filter(entry => entry.lat != null)
  return [...located, ...list.entries.filter(entry => entry.lat == null)]
}
