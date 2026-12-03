import { IntegrationId } from '@/types/integrations.types'
import {
  siFoursquare,
  siGooglemaps,
  siMapillary,
  siOpenstreetmap,
  siMapbox,
  siTripadvisor,
  siYelp,
  siWikidata,
  siWikipedia,
  siWikimediacommons,
} from 'simple-icons'

const iconMap: Record<string, any> = {
  [IntegrationId.GOOGLE_MAPS]: siGooglemaps,
  [IntegrationId.PELIAS]: siOpenstreetmap,
  [IntegrationId.GRAPHHOPPER]: siOpenstreetmap,
  [IntegrationId.OVERPASS]: siOpenstreetmap,
  [IntegrationId.YELP]: siYelp,
  [IntegrationId.FOURSQUARE]: siFoursquare,
  [IntegrationId.MAPILLARY]: siMapillary,
  [IntegrationId.NOMINATIM]: siOpenstreetmap,
  [IntegrationId.TRIPADVISOR]: siTripadvisor,
  [IntegrationId.OPENTABLE]: null,
  [IntegrationId.GEOAPIFY]: null,
  [IntegrationId.MAPBOX]: siMapbox,
  [IntegrationId.VALHALLA]: siOpenstreetmap,
  [IntegrationId.WIKIDATA]: siWikidata,
  [IntegrationId.WIKIPEDIA]: siWikipedia,
  [IntegrationId.WIKIMEDIA]: siWikimediacommons,
  [IntegrationId.OPENWEATHERMAP]: null, // Uses custom weather icon
  [IntegrationId.OPENSTREETMAP]: siOpenstreetmap,
  [IntegrationId.OPENSTREETMAP_ACCOUNT]: siOpenstreetmap,
}

export const getIntegrationIcon = (integrationId: string) => {
  return iconMap[integrationId]
}
