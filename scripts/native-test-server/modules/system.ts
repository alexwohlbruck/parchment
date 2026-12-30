import { GraphHopperIntegration } from '../../../server/src/services/integrations/graphhopper/graphhopper-integration'
import { IntegrationCapabilityId, IntegrationId } from '../../../server/src/types/integration.enums'
import type { ConfiguredIntegrationDto } from '../../../server/src/types/integration/core.types'
import { DEFAULT_ASK_PREFERENCES } from '../../../server/src/types/ask-preferences.types'
import { get, post, type Route } from '../router'
import { USER } from '../account'
import { sealBlob } from '../identity'
import { locationHistory, placeVisits } from '../fixtures/timeline'

function integration(integrationId: IntegrationId, capabilities: IntegrationCapabilityId[], extra: Partial<ConfiguredIntegrationDto> = {}): ConfiguredIntegrationDto {
  return {
    id: `int-${integrationId}`,
    integrationId,
    scheme: 'server-key',
    config: {},
    capabilities: capabilities.map((id) => ({ id, active: true, metadata: null })),
    ...extra,
  }
}

const routingMetadata = new GraphHopperIntegration().capabilities.routing.metadata

export const configuredIntegrations = (): ConfiguredIntegrationDto[] => [
  integration(IntegrationId.BARRELMAN, [IntegrationCapabilityId.SEARCH, IntegrationCapabilityId.AUTOCOMPLETE, IntegrationCapabilityId.GEOCODING, IntegrationCapabilityId.PLACE_INFO, IntegrationCapabilityId.SPATIAL_PARENTS, IntegrationCapabilityId.SPATIAL_CHILDREN, IntegrationCapabilityId.TILE_SERVER]),
  {
    ...integration(IntegrationId.GRAPHHOPPER, [IntegrationCapabilityId.ROUTING]),
    capabilities: [{ id: IntegrationCapabilityId.ROUTING, active: true, metadata: routingMetadata }],
  },
  integration(IntegrationId.TRANSITLAND, [IntegrationCapabilityId.TRANSIT_ROUTING]),
  integration(IntegrationId.GOOGLE_MAPS, [IntegrationCapabilityId.PLACE_INFO]),
  integration(IntegrationId.MAPILLARY, [IntegrationCapabilityId.STREET_VIEW], { config: { accessToken: 'native-test' } }),
  integration(IntegrationId.OPENWEATHERMAP, [IntegrationCapabilityId.WEATHER]),
  integration(IntegrationId.OPENROUTER, [IntegrationCapabilityId.LANGUAGE_MODEL]),
  integration(IntegrationId.DAWARICH, [IntegrationCapabilityId.LOCATION_HISTORY], {
    name: 'Dawarich',
    scheme: 'user-e2ee',
    userId: USER.id,
    encryptedConfig: sealBlob(`integration-config:${IntegrationId.DAWARICH}`, { url: 'https://dawarich.example', apiToken: 'native-test' }).encryptedBlob,
  }),
]

export const preferences = () => ({
  language: 'en-US',
  unitSystem: 'imperial',
  navigation: {},
  ask: DEFAULT_ASK_PREFERENCES,
  app: {},
})

export const routes: Route[] = [
  get('/integrations/configured', configuredIntegrations),
  get('/users/me/preferences', preferences),
  post('/realtime/ticket', () => ({ ticket: crypto.randomUUID(), expiresAt: Date.now() + 30_000 })),
  get('/location-history', ({ query }) => locationHistory(query)),
  get('/location-history/place', placeVisits),
]
