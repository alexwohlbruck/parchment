import { IntegrationId } from '../../../types/integration.types'
import { Integration } from '../../../types/integration.types'
import { GoogleMapsIntegration } from '../google-maps/google-maps-integration'
import { FoursquareIntegration } from '../foursquare/foursquare-integration'
import { PeliasIntegration } from '../pelias/pelias-integration'
import { NominatimIntegration } from '../nominatim/nominatim-integration'
import { OverpassIntegration } from '../overpass/overpass-integration'
import { MapboxIntegration } from '../mapbox/mapbox-integration'
import { ValhallaIntegration } from '../valhalla/valhalla-integration'
import { GraphHopperIntegration } from '../graphhopper/graphhopper-integration'
import { MapillaryIntegration } from '../mapillary/mapillary-integration'
import { TransitlandIntegration } from '../transitland/transitland-integration'
import { GeoapifyIntegration } from '../geoapify/geoapify-integration'
import { WikidataIntegration } from '../wikidata/wikidata-integration'
import { WikipediaIntegration } from '../wikipedia/wikipedia-integration'
import { WikimediaIntegration } from '../wikimedia/wikimedia-integration'
import { OpenWeatherMapIntegration } from '../openweathermap/openweathermap-integration'
import { AxiomIntegration } from '../axiom/axiom-integration'
import { BarrelmanIntegration } from '../barrelman/barrelman-integration'
import { OpenStreetMapIntegration } from '../openstreetmap/osm-account-integration'
import { OpenStreetMapSystemIntegration } from '../openstreetmap/osm-oauth-app-integration'
import { DawarichIntegration } from '../dawarich/dawarich-integration'
import { UberIntegration } from '../uber/uber-integration'
import { LyftIntegration } from '../lyft/lyft-integration'
import { OpenAqIntegration } from '../openaq/openaq-integration'
import { FirmsIntegration } from '../firms/firms-integration'
import { EsriIntegration } from '../esri/esri-integration'
import { QuackbackIntegration } from '../quackback/quackback-integration'
import { MangroveIntegration } from '../mangrove/mangrove-integration'
import { OpenRouterIntegration } from '../openrouter/openrouter-integration'
import { LiteApiIntegration } from '../liteapi/liteapi-integration'
import { SerpApiIntegration } from '../serpapi/serpapi-integration'

/** Registered in this order. */
const DEFAULT_INTEGRATIONS = [
  AxiomIntegration,
  GoogleMapsIntegration,
  FoursquareIntegration,
  PeliasIntegration,
  NominatimIntegration,
  OverpassIntegration,
  MapboxIntegration,
  ValhallaIntegration,
  GraphHopperIntegration,
  MapillaryIntegration,
  TransitlandIntegration,
  GeoapifyIntegration,
  WikidataIntegration,
  WikipediaIntegration,
  WikimediaIntegration,
  OpenWeatherMapIntegration,
  BarrelmanIntegration,
  OpenStreetMapSystemIntegration,
  OpenStreetMapIntegration,
  DawarichIntegration,
  UberIntegration,
  LyftIntegration,
  OpenAqIntegration,
  FirmsIntegration,
  EsriIntegration,
  QuackbackIntegration,
  MangroveIntegration,
  OpenRouterIntegration,
  LiteApiIntegration,
  SerpApiIntegration,
]

/**
 * Registry for all integrations
 */
export class IntegrationRegistry {
  private integrations: Map<IntegrationId, Integration<any>> = new Map()

  constructor() {
    this.registerDefaultIntegrations()
  }

  private registerDefaultIntegrations(): void {
    for (const Integration of DEFAULT_INTEGRATIONS) this.registerIntegration(new Integration())
  }

  /**
   * Register a new integration
   * @param integration The integration to register
   */
  registerIntegration(integration: Integration<any>): void {
    this.integrations.set(integration.integrationId, integration)
  }

  /**
   * Get an integration by its integration ID
   * @param integrationId The integration ID
   * @returns The integration instance, or undefined if not found
   */
  getIntegration(integrationId: IntegrationId): Integration<any> | undefined {
    return this.integrations.get(integrationId)
  }
}
