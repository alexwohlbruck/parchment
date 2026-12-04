export enum IntegrationId {
  GOOGLE_MAPS = 'google-maps',
  PELIAS = 'pelias',
  OVERPASS = 'overpass',
  GRAPHHOPPER = 'graphhopper',
  YELP = 'yelp',
  OPENTABLE = 'opentable',
  FOURSQUARE = 'foursquare',
  MAPILLARY = 'mapillary',
  NOMINATIM = 'nominatim',
  TRIPADVISOR = 'tripadvisor',
  GEOAPIFY = 'geoapify',
  MAPBOX = 'mapbox',
  VALHALLA = 'valhalla',
  TRANSITLAND = 'transitland',
  WIKIDATA = 'wikidata',
  WIKIPEDIA = 'wikipedia',
  WIKIMEDIA = 'wikimedia',
  OPENWEATHERMAP = 'openweathermap',
  /** Observability / log shipping. System-only; configures OTLP export (e.g. Axiom). */
  AXIOM = 'axiom',
  BARRELMAN = 'barrelman',
  OPENSTREETMAP = 'openstreetmap',
  OPENSTREETMAP_ACCOUNT = 'openstreetmap-account',
  /** Dawarich self-hosted location history. Phase-1 plumbing-only: no capabilities yet. */
  DAWARICH = 'dawarich',
  /** Rideshare providers — price/time estimates + booking deep links. */
  UBER = 'uber',
  LYFT = 'lyft',
  /** OpenAQ — open air-quality ground-station data (Environment overlay + widget). */
  OPENAQ = 'openaq',
  /** NASA FIRMS — active-fire satellite detections (Environment wildfire overlay). */
  FIRMS = 'firms',
  /** Esri — World Imagery for the satellite map, through ArcGIS Location Platform. */
  ESRI = 'esri',
  /** Quackback — backend for the in-app feedback form. System-only, config-only. */
  QUACKBACK = 'quackback',
  /** Mangrove — open, signed place reviews (mangrove.reviews). */
  MANGROVE = 'mangrove',
  /** OpenRouter — the language model behind Ask. System key or a user's own. */
  OPENROUTER = 'openrouter',
  /** LiteAPI (Nuitée) — live hotel room rates and a white-label booking site. */
  LITEAPI = 'liteapi',
  /** SerpApi — Google Hotels prices from every seller of a hotel. */
  SERPAPI = 'serpapi',
}

export enum IntegrationCapabilityId {
  SEARCH = 'search',
  SEARCH_CATEGORY = 'searchCategory',
  BRAND_CATALOG = 'brandCatalog',
  AUTOCOMPLETE = 'autocomplete',
  GEOCODING = 'geocoding',
  PLACE_INFO = 'placeInfo',
  ROUTING = 'routing',
  MAP_ENGINE = 'mapEngine',
  MAP_LAYER = 'mapLayer',
  STREET_VIEW = 'streetView',
  TRANSIT_DATA = 'transitData',
  WEATHER = 'weather',
  LOGGING = 'logging',
  SPATIAL_PARENTS = 'spatialParents',
  SPATIAL_CHILDREN = 'spatialChildren',
  SEARCH_ALONG_ROUTE = 'searchAlongRoute',
  OSM_MAP_EDIT = 'osmMapEdit',
  TILE_SERVER = 'tileServer',
  LOCATION_HISTORY = 'locationHistory',
  TRANSIT_ROUTING = 'transitRouting',
  RIDESHARE_ESTIMATE = 'rideshareEstimate',
  FEEDBACK = 'feedback',
  REVIEWS = 'reviews',
  TTS = 'tts',
  LANGUAGE_MODEL = 'languageModel',
  HOTEL_RATES = 'hotelRates',
  HOTEL_PRICES = 'hotelPrices',
}
