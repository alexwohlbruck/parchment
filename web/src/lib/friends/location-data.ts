/**
 * Shape of a location sample shared between friends. Kept here because the
 * v2 encrypt/decrypt helpers in this file + consumers in
 * `useFriendLocations.ts` / `useE2eeLocationBroadcast.ts` all import it.
 *
 * The v1 encrypt/decrypt functions that used to live here
 * (`encryptLocation`, `decryptLocation`, `encryptLocationForFriend`,
 * `decryptLocationFromFriend`) have been removed — all production flows go
 * through `encryptLocationForFriendV2` / `decryptLocationFromFriendV2` with
 * proper AAD binding.
 */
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
