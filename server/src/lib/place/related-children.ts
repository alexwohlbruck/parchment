import type { Place } from '../../types/place.types'
import * as turf from '@turf/turf'

/** OSM types too granular/noisy to show when unnamed. */
const REQUIRE_NAME_TYPES = new Set([
  'bench', 'picnic_table', 'waste_basket', 'waste_bin', 'recycling',
  'bollard', 'fire_hydrant', 'street_lamp', 'manhole', 'post_box',
  'information', 'guidepost', 'advertising', 'vending_machine',
])

/** Structural OSM types that are always shown even when unnamed. */
const STRUCTURAL_TYPES = new Set([
  'apartment building', 'apartment complex', 'building', 'residential building',
  'commercial building', 'office building', 'dormitory',
])

/** Max number of unnamed non-structural items of the same type to include. */
const MAX_UNNAMED_PER_TYPE = 2

interface ScoredPlace {
  place: Place
  relevance: number
  presetOrder: number
  dist: number
}

/**
 * Filter, score, sort, and deduplicate a flat list of candidate child places.
 * Returns a ranked array ready for pagination.
 */
export function scoreAndRankChildren(
  places: Place[],
  excludeId: string,
  presetIds: string[],
  centerLat: number,
  centerLng: number,
): Place[] {
  const centerPoint = turf.point([centerLng, centerLat])

  const scored: ScoredPlace[] = places
    .filter((p) => p.id !== excludeId)
    .filter((p) => {
      const hasName = Boolean(p.name?.value)
      if (hasName) return true
      const addr = p.address?.value
      if (addr?.street1 || addr?.formatted) return true
      const typeRaw = (p.placeType?.value || '').toLowerCase().replace(/\s+/g, '_')
      return !REQUIRE_NAME_TYPES.has(typeRaw)
    })
    .map((p) => {
      const hasName = Boolean(p.name?.value)
      const addr = p.address?.value
      const hasAddress = Boolean(addr?.street1 || addr?.formatted)
      const relevance = (hasName ? 2 : 0) + (hasAddress ? 1 : 0)

      const presetId = p.icon?.presetId || ''
      const idx = presetIds.findIndex((pid) => presetId === pid || presetId.startsWith(pid))
      const presetOrder = idx === -1 ? presetIds.length : idx

      const center = p.geometry?.value?.center
      const dist = center
        ? turf.distance(centerPoint, turf.point([center.lng, center.lat]), { units: 'meters' })
        : Infinity

      return { place: p, relevance, presetOrder, dist }
    })

  scored.sort((a, b) => b.relevance - a.relevance || a.presetOrder - b.presetOrder || a.dist - b.dist)

  const typeCount = new Map<string, number>()
  return scored
    .filter(({ place, relevance }) => {
      if (relevance > 0) return true
      const typeKey = (place.placeType?.value || '').toLowerCase()
      if (STRUCTURAL_TYPES.has(typeKey)) return true
      const count = typeCount.get(typeKey) || 0
      if (count >= MAX_UNNAMED_PER_TYPE) return false
      typeCount.set(typeKey, count + 1)
      return true
    })
    .map((s) => s.place)
}
