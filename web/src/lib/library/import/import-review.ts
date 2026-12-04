import { haversineMeters } from '@/lib/geo/geo-line'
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

export interface LatLng {
  lat: number
  lng: number
}

const ANCHOR_RADIUS_M = 100_000
const MAX_ANCHORS = 4

/** Guesses are left out: one in the wrong city would pull every later search after it. */
function placedPoints(entries: ImportList['entries'], resolved: ResolvedByKey): LatLng[] {
  return entries.flatMap(entry => {
    const place = resolved[entry.key]?.place
    return place && resolved[entry.key].status !== 'guessed' ? [place] : []
  })
}

/** The middle of the places already placed among these entries, to steer name searches for the rest. */
export function placedCenter(entries: ImportList['entries'], resolved: ResolvedByKey): LatLng | undefined {
  const points = placedPoints(entries, resolved)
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

/**
 * Where the places found so far gather, biggest group first, and then
 * `fallback` unless it's in one of them. A list with no positions of its own is
 * searched around each in turn, since one middle of two cities is in neither.
 */
export function searchAnchors(entries: ImportList['entries'], resolved: ResolvedByKey, fallback: LatLng): LatLng[] {
  const groups: (LatLng & { count: number })[] = []
  for (const point of placedPoints(entries, resolved)) {
    const group = groups.find(g => haversineMeters(g.lat, g.lng, point.lat, point.lng) <= ANCHOR_RADIUS_M)
    if (!group) {
      groups.push({ lat: point.lat, lng: point.lng, count: 1 })
      continue
    }
    group.lat = (group.lat * group.count + point.lat) / (group.count + 1)
    group.lng = (group.lng * group.count + point.lng) / (group.count + 1)
    group.count++
  }
  const anchors: LatLng[] = groups.sort((a, b) => b.count - a.count).map(({ lat, lng }) => ({ lat, lng }))
  if (!anchors.some(a => haversineMeters(a.lat, a.lng, fallback.lat, fallback.lng) <= ANCHOR_RADIUS_M)) anchors.push(fallback)
  return anchors.slice(0, MAX_ANCHORS)
}
