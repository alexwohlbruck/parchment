export const CURRENT_LOCATION_ID = 'current-location'

interface Fix {
  latitude: number | null
  longitude: number | null
}

/** Whether the geolocation reading is a real position: vueuse reports Infinity until the first fix. */
export function hasUsableFix(coords: Fix): coords is { latitude: number; longitude: number } {
  return !!coords.latitude && !!coords.longitude && coords.latitude !== Infinity && coords.longitude !== Infinity
}
