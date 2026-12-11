import {
  IntegrationDefinition,
  IntegrationId,
  IntegrationScope,
} from '../../../types/integration.types'
import { integrationManager } from '..'
import { OSM_SERVERS } from '../openstreetmap/osm-oauth-app-integration'

// Available integration definitions
export const availableIntegrations: IntegrationDefinition[] = [
  {
    id: IntegrationId.MAPBOX,
    icon: 'mapbox',
    name: 'Mapbox',
    description: 'Interactive maps, geocoding, and navigation',
    color: '#4264FB',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.MAPBOX)
    },
    paid: true,
    cloud: true,
    configSchema: 'mapboxSchema',
    publicFields: ['accessToken'],
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.GOOGLE_MAPS,
    icon: 'googlemaps',
    name: 'Google Maps',
    description: 'Comprehensive mapping and location services',
    color: '#4285F4',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.GOOGLE_MAPS,
      )
    },
    paid: true,
    cloud: true,
    configSchema: 'googleMapsSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.FOURSQUARE,
    icon: 'foursquare',
    name: 'Foursquare',
    description:
      'Global POI coverage, reviews, photos, and hours — blends into search and enriches place details',
    color: '#F94877',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.FOURSQUARE,
      )
    },
    paid: true,
    cloud: true,
    configSchema: 'foursquareSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.PELIAS,
    icon: 'openstreetmap',
    name: 'Pelias',
    description: 'Open-source geocoding and search',
    color: '#7EBC6F',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.PELIAS)
    },
    paid: false,
    cloud: false,
    configSchema: 'peliasSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  // TODO: Add dynamic API and access key management to Barrelman,
  // with a UI to create, rotate, and revoke keys.
  {
    id: IntegrationId.BARRELMAN,
    name: 'Barrelman',
    description: 'OSM geospatial engine — search, tiles, spatial queries, routing',
    color: '#1A73A7',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.BARRELMAN,
      )
    },
    paid: false,
    cloud: false,
    configSchema: 'barrelmanSchema',
    publicFields: ['host'],
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OVERPASS,
    icon: 'openstreetmap',
    name: 'Overpass API',
    description: 'OpenStreetMap data filtering and retrieval',
    color: '#7EBC6F',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.OVERPASS,
      )
    },
    paid: false,
    cloud: false,
    configSchema: 'overpassSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.NOMINATIM,
    icon: 'openstreetmap',
    name: 'Nominatim',
    description: 'Open-source geocoding and reverse geocoding',
    color: '#7EBC6F',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.NOMINATIM,
      )
    },
    paid: false,
    cloud: false,
    configSchema: 'nominatimSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.VALHALLA,
    icon: 'openstreetmap',
    name: 'Valhalla',
    description: 'Open-source routing engine for multimodal navigation',
    color: '#1976D2',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.VALHALLA,
      )
    },
    paid: false,
    cloud: false,
    configSchema: 'valhallaSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.GRAPHHOPPER,
    icon: 'openstreetmap',
    name: 'GraphHopper',
    description: 'Fast and efficient routing engine with custom models',
    color: '#F7941E',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.GRAPHHOPPER,
      )
    },
    paid: false, // Can be self-hosted (free) or use API (paid)
    cloud: false, // Supports both self-hosted and cloud
    configSchema: 'graphhopperSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.MAPILLARY,
    icon: 'mapillary',
    name: 'Mapillary',
    description: 'Street-level imagery platform',
    color: '#05CB63',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.MAPILLARY,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'mapillarySchema',
    publicFields: ['accessToken'],
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.TRANSITLAND,
    name: 'Transitland',
    description: 'Transit routes tiles and APIs',
    color: '#0EA5E9',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.TRANSITLAND,
      )
    },
    paid: true,
    cloud: true,
    configSchema: 'transitlandSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.GEOAPIFY,
    name: 'Geoapify',
    description: 'Places and location services',
    color: '#FF6B35',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.GEOAPIFY,
      )
    },
    paid: true,
    cloud: true,
    configSchema: 'geoapifySchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.WIKIDATA,
    icon: 'wikidata',
    name: 'Wikidata',
    description: 'Structured knowledge base for enriching place information',
    color: '#339966',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.WIKIDATA,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'wikidataSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.WIKIPEDIA,
    icon: 'wikipedia',
    name: 'Wikipedia',
    description: 'Free encyclopedia content and place descriptions',
    color: '#888',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.WIKIPEDIA,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'wikipediaSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.WIKIMEDIA,
    icon: 'wikimediacommons',
    name: 'Wikimedia Commons',
    description: 'Free media repository for place images',
    color: '#006699',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.WIKIMEDIA,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'wikimediaSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.MANGROVE,
    name: 'Mangrove',
    description: 'Open, community-written place reviews and ratings',
    color: '#2F9E44',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.MANGROVE,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'mangroveSchema',
    publicFields: ['signerClientId'],
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OPENWEATHERMAP,
    name: 'OpenWeatherMap',
    description: 'Weather data and air quality information',
    color: '#EB6E4B',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.OPENWEATHERMAP,
      )
    },
    paid: true,
    cloud: true,
    configSchema: 'apiKeySchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OPENAQ,
    name: 'OpenAQ',
    description: 'Open air-quality data from ground monitoring stations',
    color: '#2E7D32',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.OPENAQ)
    },
    paid: false,
    cloud: true,
    configSchema: 'apiKeySchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.FIRMS,
    icon: 'nasa',
    name: 'NASA FIRMS',
    description: 'Active wildfire detections from satellite (VIIRS/MODIS)',
    color: '#E64A19',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.FIRMS)
    },
    paid: false,
    cloud: true,
    configSchema: 'firmsMapKeySchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.ESRI,
    icon: 'esri',
    name: 'Esri',
    description: 'World Imagery for the satellite map, through ArcGIS Location Platform',
    color: '#0079C1',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.ESRI)
    },
    paid: false,
    cloud: true,
    configSchema: 'esriSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.AXIOM,
    name: 'Axiom',
    description:
      'Send server logs and traces to Axiom for debugging and monitoring. Optional; leave unset for logs to stdout only.',
    color: '#888',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.AXIOM)
    },
    paid: false,
    cloud: true,
    configSchema: 'axiomSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.QUACKBACK,
    name: 'Quackback',
    description:
      'Back the in-app feedback form with a self-hosted Quackback instance. Leave unset to hide feedback from the app.',
    color: '#F5C518',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.QUACKBACK)
    },
    paid: false,
    cloud: true,
    configSchema: 'quackbackSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OPENROUTER,
    name: 'OpenRouter',
    description:
      'The language model behind Ask. Set system-wide to offer Ask to premium members, or add your own key to use it on any plan.',
    color: '#6467F2',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.OPENROUTER)
    },
    paid: true,
    cloud: true,
    configSchema: 'openrouterSchema',
    scope: [IntegrationScope.SYSTEM, IntegrationScope.USER],
  },
  {
    id: IntegrationId.LITEAPI,
    name: 'LiteAPI',
    description: 'Live hotel room prices, booked on your LiteAPI white-label site',
    color: '#5B3DF5',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.LITEAPI)
    },
    paid: false,
    cloud: true,
    configSchema: 'liteapiSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.SERPAPI,
    name: 'SerpApi',
    description: 'Every seller\'s price for a hotel, from Google Hotels',
    color: '#2E7D5B',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(IntegrationId.SERPAPI)
    },
    paid: true,
    cloud: true,
    configSchema: 'serpapiSchema',
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OPENSTREETMAP,
    icon: 'openstreetmap',
    name: 'OpenStreetMap',
    description:
      'Configure OSM OAuth application credentials for user authentication',
    color: '#7EBC6F',
    capabilities: [],
    paid: false,
    cloud: true,
    configSchema: 'openstreetmapSystemSchema',
    resolvePublicConfig: (config) => {
      const server = config.server || 'production'
      let serverUrl: string
      if (server === 'custom' && config.customServerUrl) {
        serverUrl = config.customServerUrl.replace(/\/+$/, '')
      } else {
        serverUrl = OSM_SERVERS[server] || OSM_SERVERS.production
      }
      return { serverUrl }
    },
    scope: [IntegrationScope.SYSTEM],
  },
  {
    id: IntegrationId.OPENSTREETMAP_ACCOUNT,
    icon: 'openstreetmap',
    name: 'OpenStreetMap Account',
    description:
      'Connect your OSM account to add notes, comments, and make quick edits',
    color: '#7EBC6F',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.OPENSTREETMAP_ACCOUNT,
      )
    },
    paid: false,
    cloud: true,
    configSchema: 'openstreetmapOAuthSchema',
    publicFields: [
      'osmDisplayName',
      'osmProfileImageUrl',
      'osmAccountCreated',
      'osmChangesetCount',
      'osmTraceCount',
    ],
    authType: 'oauth2',
    scope: [IntegrationScope.USER],
    requiresSystemIntegration: IntegrationId.OPENSTREETMAP,
  },
  {
    id: IntegrationId.DAWARICH,
    name: 'Dawarich',
    description: 'Self-hosted location history',
    color: '#2F5DFF',
    get capabilities() {
      return integrationManager.getIntegrationCapabilities(
        IntegrationId.DAWARICH,
      )
    },
    paid: false,
    cloud: false,
    configSchema: 'dawarichSchema',
    scope: [IntegrationScope.USER],
    supportedSchemes: ['user-e2ee'],
  },
]
