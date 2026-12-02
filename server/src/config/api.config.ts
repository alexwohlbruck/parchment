export const API_CONFIG = {
  YELP: {
    API_KEY: process.env.YELP_API_KEY,
    BASE_URL: 'https://api.yelp.com/v3',
  },
  GOOGLE_MAPS: {
    API_KEY: process.env.GOOGLE_MAPS_API_KEY,
    BASE_URL: 'https://maps.googleapis.com/maps/api',
  },
  APPLE_MAPS: {
    TEAM_ID: process.env.APPLE_MAPS_TEAM_ID,
    KEY_ID: process.env.APPLE_MAPS_KEY_ID,
    /** The .p8 key's PEM, with literal \n allowed for single-line env files. */
    PRIVATE_KEY: process.env.APPLE_MAPS_PRIVATE_KEY?.replace(/\\n/g, '\n'),
    BASE_URL: 'https://maps-api.apple.com/v1',
  },
}
