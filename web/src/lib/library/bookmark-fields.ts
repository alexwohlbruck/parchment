import type { ThemeColor } from '@/lib/color/theme-color'
import type { CreateBookmarkParams } from '@/types/library.types'
import type { Place } from '@/types/place.types'

/** What a saved copy of `place` records, once it is known to be saveable. */
export function bookmarkFields(
  place: Place,
  center: { lat: number; lng: number },
  name: string | undefined,
  iconColor: ThemeColor,
): CreateBookmarkParams {
  const placeIcon = place.icon
  return {
    externalIds: place.externalIds,
    name: name || place.name.value || '',
    address: place.address?.value.formatted,
    lat: center.lat,
    lng: center.lng,
    icon: placeIcon?.icon,
    iconPack: placeIcon?.iconPack,
    iconColor,
  }
}
