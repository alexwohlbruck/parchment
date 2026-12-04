import { capitalize } from '@/lib/string'
import { Place, type PlaceCategory } from '@/types/place.types'
import type { AutocompleteResult, PlaceSearchResult, SearchResult } from '@/types/search.types'
import { formatAddress } from '@/lib/place/place-details'
import { AppRoute } from '@/router/app-route'
import { CURRENT_LOCATION_ID } from '@/lib/directions/current-location'
import type { IconPack } from '@/types/icon.types'

export function isPlaceSearchResult(result: SearchResult): result is PlaceSearchResult {
  return result.type === 'place' || result.type === 'transit_route' || result.type === 'transit_stop'
}

/**
 * Get the icon name as a string for use with ItemIcon component
 */
export function getSearchResultIconName(place: Place): string {
  // Handle current location
  if (place.id === CURRENT_LOCATION_ID) {
    return 'Locate'
  }

  // Handle bookmarks - use the stored icon from the database
  if (place.placeType.value === 'bookmark' && place.bookmark?.icon) {
    const iconName = place.bookmark.icon
    // Remove 'Icon' suffix if present for ItemIcon component
    return iconName.endsWith('Icon') ? iconName.slice(0, -4) : iconName
  }

  // Use place icon from OSM preset matching
  if (place.icon?.icon) {
    return place.icon.icon
  }

  return 'MapPin'
}

/**
 * Get the icon pack for a place (lucide or maki)
 */
export function getSearchResultIconPack(place: Place): IconPack {
  if (place.id === CURRENT_LOCATION_ID) return 'lucide'
  if (place.placeType.value === 'bookmark' && place.bookmark?.icon) return 'lucide'
  return place.icon?.iconPack || 'lucide'
}

/**
 * Get the place category for coloring
 */
export function getSearchResultCategory(place: Place): PlaceCategory {
  return place.icon?.category || 'default'
}

/**
 * Get the display name for a search result
 */
export function getSearchResultName(place: Place): string {
  // Handle bookmarks - always use bookmark name over place name
  if (place.placeType?.value === 'bookmark' && place.bookmark) {
    return place.bookmark.name
  }

  // Handle current location
  if (place.id === CURRENT_LOCATION_ID) {
    return place.name?.value || 'Current location'
  }

  // If place has a name, use it
  if (place.name?.value) {
    return place.name?.value
  }

  // For unnamed places, prefer the type label (e.g. "Drinking Water") over
  // address — but skip geometry-type fallbacks like "Point" / "Area" /
  // "Polygon" that some integrations (Overpass, Nominatim) emit when no
  // real category is available. Those should fall through to the address.
  const type = place.placeType?.value
  if (type && !GENERIC_PLACE_TYPES.has(type)) {
    return capitalize(type)
  }

  // Last resort: formatted address
  return formatAddress(place)
}

// Pseudo-types that some reverse-geocoding integrations return when they
// can't resolve a real category — treat these as "no useful type" so
// display code falls through to the formatted address.
const GENERIC_PLACE_TYPES = new Set([
  'place',
  'Point',
  'LineString',
  'Polygon',
  'MultiPolygon',
  'Line',
  'Area',
  'poi',
])

/**
 * Everything an autocomplete row knows that a `Place` can hold.
 *
 * Autocomplete rows are deliberately thin — the server sends only what a
 * suggestion list needs — but the record they become is what downstream
 * surfaces render from, so anything the row does carry (its resolved icon,
 * category colour, transit refs) has to survive the conversion. Dropping
 * them here is what left a waypoint picked from the directions input with a
 * grey pin instead of its own POI glyph.
 */
function autocompleteIcon(result: AutocompleteResult) {
  if (!result.icon) return undefined
  return {
    icon: result.icon,
    iconPack: result.iconPack ?? 'lucide',
    category: (result.iconCategory as PlaceCategory) ?? 'default',
  }
}

/** Transit refs, present only on GTFS line / stop suggestions. */
function autocompleteTransit(result: AutocompleteResult) {
  return {
    ...(result.transitLine ? { transitLine: result.transitLine } : {}),
    ...(result.transitStop ? { transitStop: result.transitStop } : {}),
  }
}

/**
 * Convert an AutocompleteResult object to a legacy Place object for compatibility
 */
export function autocompleteResultToPlace(result: AutocompleteResult): Place {
  const shared = {
    geometry: {
      value: {
        type: 'point',
        center: {
          lat: result.lat,
          lng: result.lng,
        },
      },
    },
    icon: autocompleteIcon(result),
    ...autocompleteTransit(result),
  }

  if (result.type === 'bookmark') {
    return {
      ...shared,
      id: result.id,
      name: { value: result.title },
      externalIds: {},
      address: result.description
        ? { value: { formatted: result.description } }
        : null,
      placeType: { value: 'bookmark' },
      bookmark: {
        id: result.id,
        name: result.title,
        icon: result.icon || 'map-pin',
        iconColor: result.color || 'magenta',
      },
    } as unknown as Place // TODO: Fix this
  }

  if (result.type === 'current_location') {
    return {
      ...shared,
      id: CURRENT_LOCATION_ID,
      name: { value: result.title },
      externalIds: {},
      address: null,
      placeType: { value: 'current_location' },
    } as unknown as Place
  }

  if (result.type === 'transit_stop' || result.type === 'transit_route') {
    return {
      ...shared,
      id: result.id,
      name: { value: result.title },
      externalIds: {},
      address: result.description
        ? { value: { formatted: result.description } }
        : null,
      placeType: { value: result.type },
    } as unknown as Place
  }

  // Default for 'place' type and fallback
  return {
    ...shared,
    id: result.id,
    name: { value: result.title },
    externalIds: {},
    address: result.description
      ? { value: { formatted: result.description } }
      : null,
    placeType: { value: 'place' },
  } as unknown as Place
}

export function createSearchResultsRoute(options: {
  query?: string
  categoryId?: string
  categoryName?: string
  categoryIconCategory?: string
  overpassQuery?: string
  /** Results filters to start with, by filter id. */
  filters?: Record<string, string>
}) {
  const routeQuery: Record<string, string> = {}

  if (options.query) routeQuery.q = options.query
  if (options.categoryId) routeQuery.categoryId = options.categoryId
  if (options.categoryName) routeQuery.categoryName = options.categoryName
  if (options.categoryIconCategory) routeQuery.categoryIconCategory = options.categoryIconCategory
  if (options.overpassQuery) routeQuery.overpassQuery = options.overpassQuery
  for (const [id, value] of Object.entries(options.filters ?? {})) {
    routeQuery[`f.${id}`] = value
  }

  return {
    name: AppRoute.SEARCH_RESULTS,
    query: routeQuery,
  }
}

/** Every location of a brand. The name keeps its casing for name-only brands, whose tag values are case-sensitive. */
export function createBrandResultsRoute(brandKey: string, brandName?: string) {
  return {
    name: AppRoute.SEARCH_RESULTS,
    query: { brandKey, ...(brandName ? { brandName } : {}) },
  }
}

