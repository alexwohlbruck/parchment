import { Component } from 'vue'

import type {
  AutocompleteResponse as ServerAutocompleteResponse,
  QueryIntent,
  SearchResponse as ServerSearchResponse,
} from '@server/types/search.types'

export type {
  AutocompleteResult,
  BrandSearchMeta,
  CategoryResult,
  PlaceSearchResult,
  PlaceSearchResultType,
  QueryIntent,
  SearchOptions,
  SearchResult,
  SearchResultType,
} from '@server/types/search.types'

/** `intent` is absent from servers older than query intent. */
export type AutocompleteResponse = Omit<ServerAutocompleteResponse, 'intent'> & {
  intent?: QueryIntent
}

/** `intent` is absent from servers older than query intent. */
export type SearchResponse = Omit<ServerSearchResponse, 'intent'> & {
  intent?: QueryIntent
}

/** A selectable value a search filter offers. Structurally a `ChipOption`,
 *  which is how the filter bar renders it. */
export interface FilterOption {
  label: string
  value: string | number | boolean
  disabled?: boolean
  icon?: Component
}
