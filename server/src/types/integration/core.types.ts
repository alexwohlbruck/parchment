import type { SpeechCapability } from '../speech.types'
import type { LanguageModelCapability } from '../language-model.types'
import { Source } from '../../constants/sources'
import { IntegrationId, IntegrationCapabilityId } from '../integration.enums'
import type { IntegrationScheme } from '../../schema/integrations.schema'
import { FeedbackCapability } from './feedback.types'
import { LocationHistoryCapability } from './location-history-capability.types'
import { OsmMapEditCapability } from './osm-edit.types'
import { RideshareEstimateCapability } from './rideshare.types'
import { RoutingCapability } from './routing-capability.types'
import {
  AutocompleteCapability,
  BrandCatalogCapability,
  GeocodingCapability,
  PlaceInfoCapability,
  SearchAlongRouteCapability,
  SearchCapability,
  SearchCategoryCapability,
  SpatialChildrenCapability,
  SpatialParentsCapability,
} from './search-capabilities.types'
import { HotelPricesCapability, HotelRatesCapability } from './stay.types'
import {
  TransitDataCapability,
  TransitRoutingCapability,
} from './transit-routing.types'
import { WeatherCapability } from './weather.types'

/**
 * Shape returned by `GET /integrations/configured` per integration row.
 *
 * Covers both system rows (userId/encryptedConfig absent) and user rows
 * (userId always present; encryptedConfig present only when the row is
 * scheme='user-e2ee' and the caller owns it).
 *
 * `config` holds only the integration's `publicFields` — never secrets.
 */
export interface ConfiguredIntegrationDto {
  id: string
  integrationId: IntegrationId
  scheme: IntegrationScheme
  name?: string
  config: Record<string, any>
  capabilities: Array<{
    id: IntegrationCapabilityId
    active: boolean
    metadata: unknown
  }>
  userId?: string | null
  encryptedConfig?: string
}

// Capability interfaces

export interface MapEngineCapability {} // No methods needed for now

/** Logging / observability (e.g. OTLP export to Axiom). No methods; config-only. */
export interface LoggingCapability {}

/**
 * Per-request credentials forwarded to capabilities backed by
 * `scheme: 'user-e2ee'` integrations.
 *
 * Unlike server-key capabilities — which read cleartext config from the
 * cached integration instance — user-e2ee capabilities have no server-side
 * cleartext to read. The client decrypts its config locally and forwards
 * `endpoint` + `token` per request via headers; the server uses them only
 * for the duration of a single upstream call and never persists or logs them.
 */
export interface IntegrationCredentials {
  endpoint: string
  token: string
}

/**
 * Writing reviews from the web client, through the provider's signer. Reviews
 * are read from barrelman, which imports them, along with the place.
 */
export type ReviewsCapability = Record<string, never>

// ── Hotel rates ──────────────────────────────────────────────────────

export interface IntegrationCapabilities {
  tts?: SpeechCapability
  search?: SearchCapability
  searchCategory?: SearchCategoryCapability
  brandCatalog?: BrandCatalogCapability
  autocomplete?: AutocompleteCapability
  placeInfo?: PlaceInfoCapability
  geocoding?: GeocodingCapability
  routing?: RoutingCapability
  mapEngine?: MapEngineCapability
  transitData?: TransitDataCapability
  weather?: WeatherCapability
  logging?: LoggingCapability
  spatialParents?: SpatialParentsCapability
  spatialChildren?: SpatialChildrenCapability
  searchAlongRoute?: SearchAlongRouteCapability
  osmMapEdit?: OsmMapEditCapability
  locationHistory?: LocationHistoryCapability
  transitRouting?: TransitRoutingCapability
  rideshareEstimate?: RideshareEstimateCapability
  hotelRates?: HotelRatesCapability
  hotelPrices?: HotelPricesCapability
  feedback?: FeedbackCapability
  reviews?: ReviewsCapability
  languageModel?: LanguageModelCapability
}

/**
 * Base interface that all integrations must implement
 */
export interface Integration<Config extends Record<string, any>> {
  /**
   * The integration ID that this integration implements
   */
  readonly integrationId: IntegrationId

  /**
   * The capability IDs this integration provides
   */
  readonly capabilityIds: IntegrationCapabilityId[]

  /**
   * The capability implementations this integration provides
   */
  readonly capabilities: IntegrationCapabilities

  /**
   * The data sources this integration can access
   */
  readonly sources?: Source[]

  /**
   * Tests the connection with the given configuration
   * @param config The configuration to test
   * @returns A test result indicating success or failure
   */
  testConnection(config: Config): Promise<IntegrationTestResult>

  /**
   * Initializes the integration with the given configuration
   * @param config The configuration to use
   */
  initialize(config: Config): void

  /**
   * Validates that the configuration has all required fields
   * @param config The configuration to validate
   * @returns True if the configuration is valid, false otherwise
   */
  validateConfig(config: Config): boolean
}

export type IntegrationCapability = {
  id: IntegrationCapabilityId
  active: boolean
}

// Integration definition that will be used for available integrations
export type IntegrationDefinition = {
  id: IntegrationId
  name: string
  description: string
  color: string
  capabilities: IntegrationCapabilityId[]
  paid: boolean
  cloud: boolean
  configSchema: string // Reference to schema name used on the client
  publicFields?: string[] // Config field names safe to expose to all users (including unauthenticated)
  resolvePublicConfig?: (config: Record<string, any>) => Record<string, any> // Optional override to compute public config from raw config
  scope: IntegrationScope[] // Defines where this integration can be configured
  supportedSchemes?: IntegrationScheme[] // Which config-encryption schemes this integration accepts. Defaults to ['server-key'] for all existing integrations.
  authType?: 'form' | 'oauth2' // Defaults to 'form'. OAuth2 integrations use redirect-based auth instead of config forms.
  requiresSystemIntegration?: IntegrationId // This integration is only available when the referenced system integration is configured
}

export enum IntegrationScope {
  SYSTEM = 'system',
  USER = 'user',
}

export type IntegrationTestResult = {
  success: boolean
  message?: string
}

export interface IntegrationConfig {
  [key: string]: any
}
