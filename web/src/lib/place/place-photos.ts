import type { Place, PlacePhoto } from '@/types/place.types'

export function getPrimaryPhoto(place: Partial<Place> | null): PlacePhoto | null {
  if (!place?.photos) return null
  const primaryPhoto = place.photos.find(photo => photo.value.isPrimary)
  return primaryPhoto ? primaryPhoto.value : null
}

export function getLogoPhoto(place: Partial<Place> | null): PlacePhoto | null {
  if (!place?.photos) return null
  const logoPhoto = place.photos.find(photo => photo.value.isLogo)
  return logoPhoto ? logoPhoto.value : null
}
