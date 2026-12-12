import { Place } from '../../types/place.types'
import { MapBounds } from '../../types/integration.types'

/**
 * OSM tag keys Barrelman turns into `geo_places.categories` entries — mirrors
 * POI_KEYS in its `import/osm2pgsql-flex.lua`. A preset keyed on anything else
 * describes an attribute a place *has* rather than a kind of place, so it can
 * only be searched as a tag filter.
 */
const CATEGORY_TAG_KEYS = new Set([
  'amenity', 'shop', 'tourism', 'leisure', 'office', 'craft',
  'healthcare', 'social_facility', 'historic', 'man_made',
  'aeroway', 'public_transport', 'emergency', 'place',
  'building', 'natural', 'landuse', 'waterway', 'power',
  'railway', 'highway', 'barrier', 'entrance', 'playground',
  'club', 'gambling', 'advertising', 'cuisine',
])

export interface PresetFilter {
  /** Barrelman categories a place may have any one of; empty browses on tags alone. */
  categoryIds: string[]
  filterTags: Record<string, string>
}

/**
 * The barrelman category and extra tag filters for one set of preset tags.
 * Barrelman files a place under `key/value` for each of its primary tags, so
 * `amenity/restaurant/pizza` (`amenity=restaurant`, `cuisine=pizza`) browses
 * `amenity/restaurant` filtered on `cuisine=pizza`. The preset id's own key
 * wins when the tags hold several primary keys.
 *
 * Tags with no primary key (`internet_access=wlan`) describe something a place
 * has rather than is, and browse on tags alone.
 */
export function derivePresetFilter(
  presetId: string,
  presetTags: Record<string, string>,
): PresetFilter {
  // Wildcards can't be matched by JSONB containment.
  const concrete = Object.fromEntries(
    Object.entries(presetTags).filter(([, value]) => value !== '*'),
  )
  const idKey = presetId.split('/')[0]
  const key = CATEGORY_TAG_KEYS.has(idKey) && idKey in concrete
    ? idKey
    : Object.keys(concrete).find((k) => CATEGORY_TAG_KEYS.has(k))

  if (key) {
    const { [key]: value, ...filterTags } = concrete
    return { categoryIds: [`${key}/${value}`], filterTags }
  }
  if (Object.keys(concrete).length > 0) return { categoryIds: [], filterTags: concrete }
  return { categoryIds: presetId ? [presetId] : [], filterTags: {} }
}

/**
 * Folds filters with the same tag filter into one request: barrelman matches a
 * place in any of the listed categories, so benches and picnic tables share a
 * browse. Tag-only filters match any category and stay on their own.
 */
export function combinePresetFilters(filters: PresetFilter[]): PresetFilter[] {
  const combined = new Map<string, PresetFilter>()
  for (const filter of filters) {
    const tags = Object.entries(filter.filterTags).sort(([a], [b]) => a.localeCompare(b))
    const key = JSON.stringify([filter.categoryIds.length > 0, tags])
    const existing = combined.get(key)
    if (!existing) {
      combined.set(key, { categoryIds: [...filter.categoryIds], filterTags: filter.filterTags })
      continue
    }
    for (const id of filter.categoryIds) {
      if (!existing.categoryIds.includes(id)) existing.categoryIds.push(id)
    }
  }
  return [...combined.values()]
}

function distanceToCenter(place: Place, bounds: MapBounds): number {
  const center = place.geometry?.value?.center
  if (!center) return Infinity
  const midLat = (bounds.north + bounds.south) / 2
  const midLng = (bounds.east + bounds.west) / 2
  const dLng = (center.lng - midLng) * Math.cos((midLat * Math.PI) / 180)
  return Math.hypot(center.lat - midLat, dLng)
}

/** Nearest-first union of per-filter result lists, each a place once. */
export function mergeNearest(lists: Place[][], bounds: MapBounds): Place[] {
  const byId = new Map<string, Place>()
  for (const place of lists.flat()) {
    if (!byId.has(place.id)) byId.set(place.id, place)
  }
  return [...byId.values()].sort(
    (a, b) => distanceToCenter(a, bounds) - distanceToCenter(b, bounds),
  )
}

/** Each list's places in turn, each place once, so every list is represented near the top. */
export function interleaveUnique(lists: Place[][]): Place[] {
  const byId = new Map<string, Place>()
  const longest = Math.max(0, ...lists.map((list) => list.length))
  for (let i = 0; i < longest; i++) {
    for (const list of lists) {
      const place = list[i]
      if (place && !byId.has(place.id)) byId.set(place.id, place)
    }
  }
  return [...byId.values()]
}
