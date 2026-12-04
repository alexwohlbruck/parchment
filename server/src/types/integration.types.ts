import type { HotelCandidate } from '../lib/place/booking/hotel-match'
import { IntegrationId, IntegrationCapabilityId } from './integration.enums'
import type {
  IntegrationRecord,
  IntegrationScheme,
} from '../schema/integrations.schema'

export * from './integration/core.types'
export * from './integration/search-capabilities.types'
export * from './integration/routing-capability.types'
export * from './integration/transit-routing.types'
export * from './integration/weather.types'
export * from './integration/feedback.types'
export * from './integration/osm-edit.types'
export * from './integration/location-history-capability.types'
export * from './integration/rideshare.types'
export * from './integration/stay.types'

export {
  IntegrationId,
  IntegrationCapabilityId,
  IntegrationRecord,
  IntegrationScheme,
}

export type { HotelCandidate }
