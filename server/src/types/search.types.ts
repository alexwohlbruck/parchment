export interface CategoryResult {
  id: string
  type: 'category'
  name: string
  description?: string
  icon?: string       // raw OSM preset icon string (e.g. "temaki-bicycle_parked")
  iconName?: string   // resolved icon name ready for ItemIcon (e.g. "bicycle")
  iconPack?: 'lucide' | 'maki'
  iconCategory?: string
  color?: string
  // OSM metadata for building Overpass queries
  tags: Record<string, string>
  /** Browsed instead of `tags` when present: a place matching any one set matches. */
  tagSets?: Record<string, string>[]
  addTags?: Record<string, string>
  geometry: string[]
  fields?: string[]
  searchable: boolean
  aliases?: string[]
}

import { Place, TransitLineRef, TransitStopRef } from './place.types'

/** A brand suggestion in search results ("See all McDonald's locations"). */
export interface BrandSearchMeta {
  brandKey: string
  name: string
  wikidata?: string
  locationCount?: number
  category?: string
  /** Brand logo URL (Wikidata P154), when resolved. */
  logoUrl?: string
  /** Representative location, for map centering when navigating. */
  lat?: number
  lng?: number
}

export interface SearchResult {
  id: string
  type: 'bookmark' | 'place' | 'current_location' | 'category' | 'brand' | 'transit_route' | 'transit_stop'
  title: string
  description?: string
  icon?: string
  iconPack?: 'lucide' | 'maki'
  iconCategory?: string
  color?: string
  metadata: {
    // Bookmark metadata
    bookmark?: {
      id: string
      frequentType?: 'home' | 'work' | 'school' | 'custom'
      iconColor: string
      address?: string
      lat: number
      lng: number
      externalIds: Record<string, string>
    }
    // Place metadata
    place?: Place
    // Category metadata
    category?: {
      tags: Record<string, string>
      addTags?: Record<string, string>
      geometry: string[]
    }
    // Brand metadata
    brand?: BrandSearchMeta
    // Transit metadata (metadata.place carries the displayable pseudo-place)
    transitLine?: TransitLineRef
    transitStop?: TransitStopRef
  }
}

// Lightweight autocomplete result with minimal data
export interface AutocompleteResult {
  id: string
  type: 'bookmark' | 'place' | 'current_location' | 'category' | 'brand' | 'transit_route' | 'transit_stop'
  title: string
  description?: string
  icon?: string
  iconPack?: 'lucide' | 'maki'
  iconCategory?: string
  color?: string
  // Minimal metadata - just coordinates for navigation (optional for categories)
  lat?: number
  lng?: number
  // Category metadata for OSM queries
  category?: {
    tags: Record<string, string>
    addTags?: Record<string, string>
    geometry: string[]
  }
  // Brand metadata for the "see all locations" browse
  brand?: BrandSearchMeta
  // Transit metadata: how to open a GTFS line or GTFS-only stop
  transitLine?: TransitLineRef
  transitStop?: TransitStopRef
  /** Preset of a place large enough to hold precise destinations, like an airport's terminals. */
  arrivalPresetId?: string
}

export interface SearchOptions {
  query: string
  lat?: number
  lng?: number
  radius?: number
  maxResults?: number
  autocomplete?: boolean
}

export interface SearchResponse {
  query: string
  results: SearchResult[]
  totalCount: number
  /** The id of the one result the query clearly means: a place, category, brand or transit line. */
  match?: string
  intent: QueryIntent
}

/** What a typed query is after: a name to look up, a filtered browse, or a question. */
export interface QueryIntent {
  intent: 'lookup' | 'browse' | 'ask'
  category?: { id: string; name: string }
  /** The place attributes the query asks for, in the order typed. */
  attributes?: Array<{ id: string; name: string }>
  tags?: Record<string, string>
  openNow?: boolean
  /** "HH:mm" on the place's own clock that results must stay open until. */
  openUntil?: string
  /** "HH:mm" on the place's own clock that results must be open at. */
  openAt?: string
  /** Words no rule or category accounted for. */
  residual: string
}

export interface AutocompleteResponse {
  query: string
  results: AutocompleteResult[]
  totalCount: number
  intent: QueryIntent
}
