/**
 * User-Agent for requests to public OSM-ecosystem services. They ask clients
 * to identify themselves, and overpass-api.de rejects axios's default UA
 * outright (HTTP 406).
 */
export const APP_USER_AGENT = 'Parchment (+https://parchment.app)'
