/**
 * Data source name constants
 */
export const SOURCE = {
  OSM: 'osm',
  OPENADDRESSES: 'openaddresses',
  // Pelias geocoder (self-hosted, via Barrelman): street addresses that have no
  // geo_places/OSM row. Resolved by gid through Barrelman's /geocode/place.
  PELIAS: 'pelias',
  GOOGLE: 'google',
  WIKIDATA: 'wikidata',
  WIKIPEDIA: 'wikipedia',
  WIKIMEDIA: 'wikimedia',
  YELP: 'yelp',
  FOURSQUARE: 'foursquare',
  TRIPADVISOR: 'tripadvisor',
  OPENTABLE: 'opentable',
  VALHALLA: 'valhalla',
  GRAPHHOPPER: 'graphhopper',
  GEOAPIFY: 'geoapify',
  TRANSITLAND: 'transitland',
  OVERTURE: 'overture',
  MANGROVE: 'mangrove',
  /** A business's own website, for places OSM doesn't have yet. */
  WEB: 'web',
} as const
// TODO: Fix types for source and integration ids
export type Source = (typeof SOURCE)[keyof typeof SOURCE]

/**
 * Data source priorities
 * Higher value = higher priority
 */
export const SOURCE_PRIORITIES = {
  // Primary sources
  [SOURCE.OSM]: 100,
  [SOURCE.OPENADDRESSES]: 90,

  // Secondary sources
  [SOURCE.GOOGLE]: 80,
  [SOURCE.WIKIPEDIA]: 78, // High priority for detailed descriptions
  [SOURCE.TRANSITLAND]: 77, // High priority for transit data
  [SOURCE.OVERTURE]: 76, // Multi-source aggregated data (Overture Maps via Barrelman)
  [SOURCE.GEOAPIFY]: 75,
  [SOURCE.GRAPHHOPPER]: 72, // Routing provider - preferred routing engine
  [SOURCE.VALHALLA]: 70, // Routing provider - high priority for routing data
  [SOURCE.WIKIDATA]: 65,
  [SOURCE.WIKIMEDIA]: 45,

  // Tertiary sources
  [SOURCE.YELP]: 50,
  [SOURCE.FOURSQUARE]: 40,
  [SOURCE.TRIPADVISOR]: 40,
  [SOURCE.MANGROVE]: 35,
  [SOURCE.OPENTABLE]: 30,
  [SOURCE.WEB]: 60, // The business's own site outranks listings about it
} as const
