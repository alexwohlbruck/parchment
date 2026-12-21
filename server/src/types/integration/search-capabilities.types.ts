import { Place } from '../place.types'

export interface SearchFilter {
  access?: string[]
  fee?: 'yes' | 'no'
  hasHours?: boolean
}

export interface SearchCapability {
  searchPlaces(
    query: string,
    lat?: number,
    lng?: number,
    options?: {
      radius?: number
      limit?: number
      language?: import('../../lib/i18n/languages').Language
      sort?: 'relevance' | 'distance' | 'name'
      filter?: SearchFilter
      /** Aborts the request when the client disconnects (e.g. user kept typing). */
      signal?: AbortSignal
    },
  ): Promise<Place[]>
}

export interface AutocompleteCapability {
  getAutocomplete(
    query: string,
    lat?: number,
    lng?: number,
    options?: {
      radius?: number
      limit?: number
      language?: import('../../lib/i18n/languages').Language
      /** Aborts the request when the client disconnects (e.g. user kept typing). */
      signal?: AbortSignal
    },
  ): Promise<Place[]>
}

export interface PlaceInfoCapability {
  getPlaceInfo(
    id: string,
    options?: { language?: import('../../lib/i18n/languages').Language },
  ): Promise<Place | null>
}

export interface GeocodingCapability {
  geocode(
    query: string,
    lat?: number,
    lng?: number,
    options?: { language?: import('../../lib/i18n/languages').Language },
  ): Promise<Place[]>
  reverseGeocode(
    lat: number,
    lng: number,
    options?: { language?: import('../../lib/i18n/languages').Language },
  ): Promise<Place[]>
}

export interface MapBounds {
  north: number
  south: number
  east: number
  west: number
}

export interface SearchCategoryCapability {
  /**
   * Search POI categories, nearest-first; a place in any of `categoryIds`
   * matches, and an empty list browses on `filterTags` alone. Viewport-scoped,
   * then widened (nearest matches within a wide area) when the viewport holds
   * fewer than `minResults`, so a thin category still returns nearby results.
   * Supports `offset` for scroll pagination.
   */
  searchByCategory(
    categoryIds: string[],
    bounds: MapBounds,
    options?: {
      limit?: number
      /** Results to skip, for scroll pagination. */
      offset?: number
      /** Below this in-viewport count, widen to the nearest matches. Defaults to 6. */
      minResults?: number
      /** Extra OSM tag key/value pairs to filter results beyond the primary category. */
      filterTags?: Record<string, string>
      sort?: 'relevance' | 'distance' | 'name'
      filter?: SearchFilter
    },
  ): Promise<Place[]>
}

/** One brand from the brand catalog (aggregated across all its OSM locations). */
export interface BrandSummary {
  /** brand:wikidata QID (e.g. "Q38076") or "name:<lower>" when no QID. */
  brandKey: string
  name: string
  wikidata: string | null
  locationCount: number
  category: string | null
  repLat: number | null
  repLng: number | null
  /** Brand logo (Wikidata P154 via Commons) — resolved in the catalog. */
  logoUrl?: string | null
  /** Short brand description (Wikidata) — resolved in the catalog. */
  description?: string | null
}

export interface BrandCatalogCapability {
  /** Autocomplete over the brand catalog by name. */
  getBrands(q: string, limit?: number): Promise<BrandSummary[]>
  /** Fetch one brand by its brand_key. */
  getBrand(brandKey: string): Promise<BrandSummary | null>
  /**
   * List locations of a brand. Scopes to the given viewport first, and — when
   * the result is sparse (fewer than `minResults`) — widens to the nearest
   * locations globally so a brand is never shown as empty.
   */
  searchByBrand(
    filter: { wikidata?: string; name?: string },
    options?: {
      lat?: number
      lng?: number
      bounds?: MapBounds
      minResults?: number
      limit?: number
    },
  ): Promise<Place[]>
}

/** The building at a point; `detached` means no other building, outbuildings aside, touches it. */
export interface BuildingAtPoint {
  id: string
  tags: Record<string, string>
  areaM2: number | null
  distanceM: number
  detached: boolean
}

export interface SpatialParentsCapability {
  getContainingAreas(lat: number, lng: number): Promise<Place[]>
  getBuildingAt?(lat: number, lng: number): Promise<BuildingAtPoint | null>
}

export interface SpatialChildrenCapability {
  getChildren(areaId: string, categories?: string[], limit?: number, offset?: number): Promise<Place[]>
}

export interface SearchAlongRouteCapability {
  searchAlongRoute(
    route: { type: 'LineString'; coordinates: number[][] },
    options?: {
      query?: string
      buffer?: number
      categories?: string[]
      tags?: Record<string, string>
      limit?: number
      semantic?: boolean
      autocomplete?: boolean
    },
  ): Promise<Place[]>
}
