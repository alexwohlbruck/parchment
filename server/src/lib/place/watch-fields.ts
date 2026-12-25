import type { Place } from '../../types/place.types'

export const PLACE_FIELD_SETS = ['watch'] as const
export type PlaceFieldSet = (typeof PLACE_FIELD_SETS)[number]

/** The place page a watch shows (spec 31o), in the same shape: name, kind, hours, address, phone, rating and its point. */
export function watchPlaceFields(place: Place): Place {
  const geometry = place.geometry.value
  return {
    id: place.id,
    externalIds: place.externalIds,
    name: place.name,
    description: null,
    placeType: place.placeType,
    geometry: { ...place.geometry, value: { type: geometry.type, center: geometry.center } },
    photos: [],
    address: place.address,
    contactInfo: { phone: place.contactInfo.phone, email: null, website: null, socials: {} },
    openingHours: place.openingHours,
    amenities: {},
    ...(place.ratings && { ratings: place.ratings }),
    ...(place.icon && { icon: place.icon }),
    ...(place.timezone && { timezone: place.timezone }),
    ...(place.bookmark && { bookmark: place.bookmark }),
    ...(place.collectionIds && { collectionIds: place.collectionIds }),
    sources: place.sources,
    lastUpdated: place.lastUpdated,
    createdAt: place.createdAt,
  }
}

export function placeFields(place: Place, fields: PlaceFieldSet | undefined): Place {
  return fields === 'watch' ? watchPlaceFields(place) : place
}
