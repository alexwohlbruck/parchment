import type { Place } from '@/types/place.types'
import { formatAddress } from '@/lib/place/place-details'

/** The place the user is inside, else their address, else the coordinates to 5 decimals; null without a fix. */
export function myLocationLabel(
  place: Place | null,
  position: { lat: number; lng: number } | null,
): string | null {
  if (!position) return null
  const named = place?.id?.startsWith('coords/') ? undefined : place?.name?.value
  return named || (place && formatAddress(place)) || `${position.lat.toFixed(5)}, ${position.lng.toFixed(5)}`
}
