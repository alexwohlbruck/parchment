/** A location sample shared between friends. */
export interface LocationData {
  lat: number
  lng: number
  accuracy?: number
  altitude?: number
  altitudeAccuracy?: number
  speed?: number
  heading?: number
  battery?: number // 0-1 representing battery percentage
  batteryCharging?: boolean
  timestamp: number
}
