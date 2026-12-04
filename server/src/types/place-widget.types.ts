import type {
  AttributedValue,
  Place,
  PlaceIcon,
  SourceReference,
} from './place.types'

export enum WidgetType {
  TRANSIT = 'transit',
  RELATED_PLACES = 'related_places',
  OSM_TAGS = 'osm_tags',
  BIKESHARE = 'bikeshare',
}

/**
 * Nearest street-level image to a place, resolved from Mapillary's image
 * radius search. Powers the street imagery preview on the place detail panel.
 */
export interface StreetImageryPreview {
  imageId: string
  thumbUrl: string // ~1024px preview suitable for a card thumbnail
  isPano: boolean
  capturedAt?: number // epoch ms the image was captured
  compassAngle?: number // camera heading in degrees
  lat: number
  lng: number
  distanceMeters?: number // distance from the place center
}

/**
 * Widget data source types.
 *
 * STATIC — data is serialised into the descriptor at resolve time.
 *   The client renders immediately with no extra round-trip.
 *
 * ASYNC — data is fetched from /places/widgets/:type after page load.
 *   The client shows a skeleton placeholder while waiting.
 */
export enum WidgetDataType {
  STATIC = 'static',
  ASYNC = 'async',
}

export type RelatedPlacesStrategy = 'children' | 'parent' | 'admin'

export interface RelatedParent {
  id: string // OSM ID like "relation/123"
  name: string
  placeType: string // e.g., "Shopping Mall", "City"
  icon?: PlaceIcon // Resolved icon for display
  tags?: Record<string, string>
}

export interface RelatedPlacesData {
  strategy: RelatedPlacesStrategy
  children: Place[] // POIs inside this area (children strategy)
  parents: RelatedParent[] // Containing areas (parent/admin strategy)
  centerLat: number // Parent place center (for client-side distance display)
  centerLng: number
  hasMore?: boolean // Whether more children are available (for pagination)
  offset?: number // Current offset (for client-side pagination)
}

export interface WidgetDescriptor {
  type: WidgetType
  dataType: WidgetDataType
  title: string
  estimatedHeight: number // px, for skeleton placeholder on client (only used for ASYNC widgets)
  params: Record<string, string | number | boolean>
}

export interface WidgetResponse<T = unknown> {
  type: WidgetType
  data: AttributedValue<T>
  sources: SourceReference[]
}

export type ChipSentiment = 'positive' | 'negative' | 'neutral'

export type ChipCategory =
  | 'accessibility'
  | 'cost'
  | 'restrooms'
  | 'internet'
  | 'seating'
  | 'smoking'
  | 'food_service'
  | 'offerings'
  | 'water'
  | 'family'
  | 'lgbtq'
  | 'payment'
  | 'automation'
  | 'diet'
  | 'facilities'
  | 'recreation'
  | 'services'
  | 'cycling'
  | 'timing'

export interface DisplayChip {
  key: string           // OSM tag key (e.g. 'wheelchair')
  value: string         // OSM tag value (e.g. 'yes')
  label: string         // Pre-computed display label (e.g. 'Accessible')
  icon: string          // Lucide icon name (e.g. 'accessibility')
  sentiment: ChipSentiment
  section?: 'diet'      // Optional: route to a specific UI section
  category?: ChipCategory // Grouping category for future UI use
  searchId?: string     // Attribute or group id that browses places with this chip
}
