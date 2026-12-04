import { IntegrationId } from '../types/integration.types'

// TODO: Make these constants defined per-capability
/**
 * Integration priorities for capabilities
 * Higher value = higher priority
 */
export const INTEGRATION_PRIORITIES: Partial<Record<IntegrationId, number>> = {
  [IntegrationId.BARRELMAN]: 105, // Primary OSM engine — search, place info, spatial, tiles
  [IntegrationId.PELIAS]: 100, // Fast, self-hosted, address geocoding (OpenAddresses)
  [IntegrationId.NOMINATIM]: 90, // Free, rate-limited, geocoding fallback
  [IntegrationId.GOOGLE_MAPS]: 80, // Fast, paid, excellent coverage
  [IntegrationId.FOURSQUARE]: 55, // Paid, global POI coverage + reviews/photos; blends below OSM/Google
  [IntegrationId.WIKIPEDIA]: 78, // Free, high-quality detailed descriptions
  [IntegrationId.TRANSITLAND]: 77, // Paid, authoritative transit data
  [IntegrationId.GEOAPIFY]: 70, // Fast, paid, extensive categories but limited
  [IntegrationId.WIKIDATA]: 65, // Free, structured data, good for enrichment
  [IntegrationId.GRAPHHOPPER]: 62, // Fast, free/paid, preferred routing engine with custom models
  [IntegrationId.VALHALLA]: 60, // Fast, free, good coverage for routing
  [IntegrationId.OVERPASS]: 50, // Slowest, free, supports any OSM tags (fallback)
  [IntegrationId.WIKIMEDIA]: 45, // Free, images, depends on Wikidata
  [IntegrationId.MANGROVE]: 35, // Free, open reviews; sparse, so ranks below Foursquare
} as const
