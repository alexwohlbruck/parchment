import { Component } from 'vue'
import { TransitLineRef, TransitStopRef } from '@/types/place.types'

import type {
  AutocompleteResponse as ServerAutocompleteResponse,
  BrandSearchMeta,
  QueryIntent,
} from '@server/types/search.types'

export type {
  AutocompleteResult,
  BrandSearchMeta,
  CategoryResult,
  QueryIntent,
  SearchOptions,
} from '@server/types/search.types'

/** `intent` is absent from servers older than query intent. */
export type AutocompleteResponse = Omit<ServerAutocompleteResponse, 'intent'> & {
  intent?: QueryIntent
}

export interface SearchResult {
  id: string
  type: 'bookmark' | 'place' | 'current_location' | 'category' | 'brand' | 'transit_route' | 'transit_stop'
  title: string
  description?: string
  icon?: string
  iconCategory?: string
  color?: string
  metadata: {
    // Brand metadata
    brand?: BrandSearchMeta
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
    place?: {
      id: string
      externalIds: Record<string, string>
      address?: string
      lat: number
      lng: number
      placeType?: string
      // Rich metadata for full search results
      ratings?: {
        rating?: number
        reviewCount?: number
      }
      openingHours?: any // OpeningHours type
      contactInfo?: {
        phone?: string
        website?: string
        email?: string
      }
      amenities?: Record<string, any>
    }
    // Current location metadata
    currentLocation?: {
      lat: number
      lng: number
    }
    // Transit metadata (metadata.place carries the displayable pseudo-place)
    transitLine?: TransitLineRef
    transitStop?: TransitStopRef
  }
}

export interface SearchResponse {
  query: string
  results: SearchResult[]
  totalCount: number
  /** The id of the one result the query clearly means: a place, category, brand or transit line. */
  match?: string
  intent?: QueryIntent
}

// Legacy types for compatibility
export enum SearchResultType {
  BOOKMARK = 'bookmark',
  PLACE = 'place',
  CURRENT_LOCATION = 'current_location',
}

/** A selectable value a search filter offers. Structurally a `ChipOption`,
 *  which is how the filter bar renders it. */
export interface FilterOption {
  label: string
  value: string | number | boolean
  disabled?: boolean
  icon?: Component
}
