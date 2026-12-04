import { Component } from 'vue'

import type {
  AutocompleteResponse as ServerAutocompleteResponse,
  QueryIntent,
  SearchResponse as ServerSearchResponse,
  SearchResult as ServerSearchResult,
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

/** A server result, or the "current location" row the client adds itself. */
export type SearchResult = Omit<ServerSearchResult, 'metadata'> & {
  metadata: ServerSearchResult['metadata'] & {
    currentLocation?: {
      lat: number
      lng: number
    }
  }
}

/** `intent` is absent from servers older than query intent. */
export type SearchResponse = Omit<ServerSearchResponse, 'results' | 'intent'> & {
  results: SearchResult[]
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
