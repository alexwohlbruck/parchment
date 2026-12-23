import { SOURCE } from '../constants/sources'
import { Bookmark } from './library.types'
import {
  TransitLineRef,
  TransitStopInfo,
  TransitStopRef,
} from './place-transit.types'
import { DisplayChip, WidgetDescriptor } from './place-widget.types'
export * from './place-transit.types'
export * from './place-widget.types'

export type SourceId = (typeof SOURCE)[keyof typeof SOURCE] | string

export interface SourceReference {
  id: SourceId
  name: string
  url?: string
  updated?: string // ISO date string
  updatedBy?: string
}

export interface AttributedValue<T> {
  value: T
  sourceId: SourceId
  timestamp?: string
  updatedBy?: string
}

export interface Coordinates {
  lat: number
  lng: number
}

export interface PlaceGeometry {
  type: 'point' | 'linestring' | 'polygon' | 'multipolygon'
  center: Coordinates
  plusCode?: string
  bounds?: {
    minLat: number
    minLng: number
    maxLat: number
    maxLng: number
  }
  nodes?: Coordinates[] // For linestrings and simple polygon exterior rings
  rings?: Coordinates[][] // For polygons with holes: array of rings (first is exterior, subsequent are holes)
  polygons?: Coordinates[][][] // For multipolygons: array of polygons, each polygon is array of rings (first is exterior, subsequent are holes)
}

export interface PlacePhoto {
  url: string
  sourceId: SourceId
  width?: number
  height?: number
  alt?: string
  isPrimary?: boolean
  isCover?: boolean
  isLogo?: boolean
  /** Licence and attribution fields, where the source provides them */
  metadata?: Record<string, string>
}

export interface Review {
  id: string // Provider-native review/tip id (used for dedup + list keys)
  text: string
  /** 0–1 normalized per-review rating. Omitted when the source has no
   *  per-review score (e.g. Foursquare tips, which are unrated snippets). */
  rating?: number
  /** Display name of the author, when the source exposes one. */
  authorName?: string
  authorUrl?: string
  createdAt?: string // ISO 8601
  language?: string // BCP-47 / ISO language code
  /** Upvotes / "agree" count, when the source tracks review helpfulness. */
  helpfulCount?: number
  /** Link to the review on the source site. */
  url?: string
}

export interface Address {
  street1?: string
  street2?: string
  neighborhood?: string
  locality?: string // City/town
  region?: string // State/province
  postalCode?: string
  country?: string
  countryCode?: string // ISO country code
  formatted?: string // Full formatted address as a single string
}

export interface OpeningTime {
  day: number // 0-6, starting Sunday
  open: string // 24h format "HH:mm"
  close: string // 24h format "HH:mm"
}

export interface OpeningHours {
  regularHours: OpeningTime[] // Array of regular opening hours
  isOpen24_7: boolean // True if the place is always open
  isPermanentlyClosed: boolean // True if the place is permanently closed
  isTemporarilyClosed: boolean // True if the place is temporarily closed
  holidayHours?: Record<string, OpeningTime[]> // Key is ISO date
  rawText?: string // Original text format from source
  nextOpenDate?: string // ISO date string for when temporarily closed places will reopen
}

export interface Amenity {
  key: string
  value: string | boolean | number
  displayName?: string
}

export interface PlaceRelation {
  id: string // OSM ID (e.g., "relation/123456")
  type: 'relation' | 'way' | 'node'
  name?: string
  placeType?: string
  role?: string // Role in the relation (e.g., "platform", "stop_area", "building")
  relationshipType: 'parent' | 'child' | 'member' // How this relates to the main place
  tags?: Record<string, string> // Relevant OSM tags
}

export interface NearbyCategory {
  presetId: string // OSM preset ID, e.g. "amenity/cafe"
  name: string // Display label, e.g. "Cafes"
  icon?: string // Resolved icon name
  iconPack?: 'lucide' | 'maki'
  iconCategory?: PlaceCategory // For color theming
}

/**
 * The brand a place belongs to (from OSM brand / brand:wikidata tags). Powers
 * the "See all {brand} locations" affordance on the place detail.
 */
export interface PlaceBrand {
  /** brand:wikidata QID (e.g. "Q38076") or "name:<lower>" when no QID. */
  brandKey: string
  name: string // Display name, e.g. "McDonald's"
  wikidata?: string // brand:wikidata QID, when present
  locationCount?: number // Total locations of this brand (from the catalog)
  category?: string // Representative OSM category, e.g. "amenity/fast_food"
  logoUrl?: string // Brand logo (Wikidata P154), when resolved
}

export type PlaceCategory =
  | 'food_and_drink'
  | 'education'
  | 'medical'
  | 'sport_and_leisure'
  | 'store'
  | 'arts_and_entertainment'
  | 'commercial_services'
  | 'park'
  | 'default'

export interface PlaceIcon {
  category: PlaceCategory
  icon: string // e.g. 'restaurant', 'hospital', 'park'
  iconPack: 'lucide' | 'maki'
  presetId?: string // OSM preset ID, e.g. 'amenity/cafe'
}

/** A place still being read from the web, without a location until its address is placed. */
export type PlaceDraft = Omit<Place, 'geometry'> & Partial<Pick<Place, 'geometry'>>

/** What looking a business up on its own website found. */
export type WebPlaceLookup =
  | { status: 'found'; place: Place; corroboratedBy: string[] }
  | { status: 'mapped'; place: Place }
  /** Found and read, but without an address it can be placed at. */
  | { status: 'unplaced'; place: PlaceDraft; reason: string }
  | { status: 'not-found'; reason: string }

export interface Place {
  id: string // A unique identifier
  externalIds: Record<SourceId, string> // Source -> external ID mapping

  name: AttributedValue<string | null>
  description: AttributedValue<string> | null
  placeType: AttributedValue<string>
  geometry: AttributedValue<PlaceGeometry>
  photos: AttributedValue<PlacePhoto>[]
  address: AttributedValue<Address> | null
  contactInfo: {
    phone: AttributedValue<string> | null
    email: AttributedValue<string> | null
    /** Primary website URL (first / most prominent) */
    website: AttributedValue<string> | null
    /** All website URLs associated with the place (primary + sub-keys like website:menu). Optional — only populated by integrations that have multi-URL data. */
    websites?: AttributedValue<string[]> | null
    socials: Record<string, AttributedValue<string>>
  }
  openingHours: AttributedValue<OpeningHours> | null
  amenities: Record<string, AttributedValue<string | boolean | number>>
  ratings?: {
    rating: AttributedValue<number>
    reviewCount: AttributedValue<number>
  }
  // Individual reviews, each attributed to its source (e.g. Foursquare tips).
  reviews?: AttributedValue<Review>[]
  // Foot-traffic popularity, 0–1 (e.g. Foursquare popularity).
  popularity?: AttributedValue<number>
  // Typical busy hours, same shape as openingHours (e.g. Foursquare hours_popular).
  popularHours?: AttributedValue<OpeningHours>
  /** Links to book or order from the place on third-party sites. */
  placeActions?: AttributedValue<PlaceAction[]>
  transit?: AttributedValue<TransitStopInfo> | null
  relations?: AttributedValue<PlaceRelation[]> | null

  // Set when this "place" is really a GTFS line or GTFS-only stop from
  // barrelman search — the client opens these in the transit views instead
  // of the place detail view.
  transitLine?: TransitLineRef | null
  transitStop?: TransitStopRef | null

  // Raw OSM tags (populated for OSM-sourced places)
  tags?: Record<string, string>

  // Short human-readable summary derived from tags (e.g. "6 bicycles · Covered")
  // Generated server-side; used in search result list items
  summary?: string | null

  // Widget descriptors for additional data sections
  widgets?: WidgetDescriptor[]

  // Server-computed display chips for amenity tags
  displayChips?: DisplayChip[]

  // Nearby category chips for contextual exploration
  nearbyCategories?: NearbyCategory[]

  // Brand this place belongs to (from brand / brand:wikidata tags), for the
  // "See all {brand} locations" affordance
  brand?: PlaceBrand | null

  // Icon/category for display
  icon?: PlaceIcon

  // A business found on its own website that OSM doesn't have yet, with the
  // tags a new node for it would carry, all from that site
  unmapped?: {
    tags: Record<string, string>
    presetId: string | null
    /** Its site says it hasn't opened yet, so OSM gets it under a `construction:` prefix. */
    opensSoon?: boolean
    /** An element already on the map at the same address, with no business there now, to take over. */
    replaces?: { type: 'node' | 'way'; id: number; formerName?: string }
    /** A note for mappers carrying every tag, ready to post as it is. */
    noteText: string
  }

  // IANA timezone resolved from coordinates (e.g. "America/New_York")
  timezone?: string

  // All sources that contributed data
  sources: SourceReference[]

  // Metadata
  lastUpdated: string // ISO date string
  createdAt: string // ISO date string

  // User-specific data
  bookmark?: Bookmark
  collectionIds?: string[]
}

export type PlaceActionKind = 'reservation' | 'delivery'

export interface PlaceAction {
  kind: PlaceActionKind
  url: string
}

/** What a Google or Apple Maps link points at (`GET /places/resolve-link`): a place to open, or one to get directions to. */
export interface MapLink {
  intent: 'place' | 'directions'
  lat?: number
  lng?: number
  name?: string
  /** Text to search for, when the link carries no coordinate. */
  query?: string
}
