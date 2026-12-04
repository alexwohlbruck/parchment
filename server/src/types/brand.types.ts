import type { Place } from './place.types'
import { type MapBounds } from './integration.types'

export interface BrandHeader {
  brandKey: string
  name: string
  wikidata: string | null
  locationCount: number | null
  category: string | null
  logoUrl?: string
  description?: string
}

export interface BrandBrowseResult {
  brand: BrandHeader
  results: Place[]
}

export interface BrandBrowseOptions {
  brandName?: string // original-cased label from the client
  bounds?: MapBounds
  lat?: number
  lng?: number
  minResults?: number
  maxResults?: number
  language?: string
}
