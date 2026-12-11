/** What the place routes send, for the API reference. Documentation only: nothing validates against it. */

import { t, type TSchema } from 'elysia'
import { inSync, literals, nullable, type InSync } from '../api-docs.schemas'
import type { MapLink, StreetImageryPreview } from '../../types/place.types'
import type { ListingSummary, ProviderListing } from '../../types/place-listing.types'
import type { StayOffer } from '../../types/integration/stay.types'
import { WidgetType } from '../../types/place.types'


const loose = { additionalProperties: true }

/** An `AttributedValue<T>`: a value and the source it came from. */
export const attributed = <S extends TSchema>(value: S) =>
  t.Object({
    value,
    sourceId: t.String({ description: 'The source the value came from, e.g. `osm`.' }),
    timestamp: t.Optional(t.String()),
    updatedBy: t.Optional(t.String()),
  })

export const coordinatesSchema = t.Object({ lat: t.Number(), lng: t.Number() })

export const sourceReferenceSchema = t.Object({
  id: t.String(),
  name: t.String(),
  url: t.Optional(t.String()),
  updated: t.Optional(t.String()),
  updatedBy: t.Optional(t.String()),
})

const geometrySchema = t.Object({
  type: literals(['point', 'linestring', 'polygon', 'multipolygon']),
  center: coordinatesSchema,
  plusCode: t.Optional(t.String()),
  bounds: t.Optional(t.Object({ minLat: t.Number(), minLng: t.Number(), maxLat: t.Number(), maxLng: t.Number() })),
  nodes: t.Optional(t.Array(coordinatesSchema)),
  rings: t.Optional(t.Array(t.Array(coordinatesSchema))),
  polygons: t.Optional(t.Array(t.Array(t.Array(coordinatesSchema)))),
})

const addressSchema = t.Object({
  street1: t.Optional(t.String()),
  street2: t.Optional(t.String()),
  neighborhood: t.Optional(t.String()),
  locality: t.Optional(t.String()),
  region: t.Optional(t.String()),
  postalCode: t.Optional(t.String()),
  country: t.Optional(t.String()),
  countryCode: t.Optional(t.String()),
  formatted: t.Optional(t.String()),
})

const openingTimeSchema = t.Object({
  day: t.Number({ description: '0 is Sunday.' }),
  open: t.String({ description: '`HH:mm`, 24-hour.' }),
  close: t.String({ description: '`HH:mm`, 24-hour.' }),
})

const openingHoursSchema = t.Object({
  regularHours: t.Array(openingTimeSchema),
  isOpen24_7: t.Boolean(),
  isPermanentlyClosed: t.Boolean(),
  isTemporarilyClosed: t.Boolean(),
  holidayHours: t.Optional(t.Record(t.String(), t.Array(openingTimeSchema))),
  rawText: t.Optional(t.String()),
  nextOpenDate: t.Optional(t.String()),
})

const photoSchema = t.Object({
  url: t.String(),
  sourceId: t.String(),
  width: t.Optional(t.Number()),
  height: t.Optional(t.Number()),
  alt: t.Optional(t.String()),
  isPrimary: t.Optional(t.Boolean()),
  isCover: t.Optional(t.Boolean()),
  isLogo: t.Optional(t.Boolean()),
  metadata: t.Optional(t.Record(t.String(), t.String())),
})

const amenityValue = t.Union([t.String(), t.Boolean(), t.Number()])

const iconSchema = t.Object({
  category: t.String(),
  icon: t.String(),
  iconPack: literals(['lucide', 'maki']),
  presetId: t.Optional(t.String()),
})

const brandSchema = t.Object({
  brandKey: t.String(),
  name: t.String(),
  wikidata: t.Optional(t.String()),
  locationCount: t.Optional(t.Number()),
  category: t.Optional(t.String()),
  logoUrl: t.Optional(t.String()),
})

export const placeSchema = t.Object({
  id: t.String({ description: 'Source and id, e.g. `osm/node/6493733562`.' }),
  externalIds: t.Record(t.String(), t.String(), { description: 'Provider ids for the place, keyed by provider.' }),
  name: attributed(nullable(t.String())),
  description: nullable(attributed(t.String())),
  placeType: attributed(t.String()),
  geometry: attributed(geometrySchema),
  photos: t.Array(attributed(photoSchema)),
  address: nullable(attributed(addressSchema)),
  contactInfo: t.Object({
    phone: nullable(attributed(t.String())),
    email: nullable(attributed(t.String())),
    website: nullable(attributed(t.String())),
    websites: t.Optional(nullable(attributed(t.Array(t.String())))),
    socials: t.Record(t.String(), attributed(t.String())),
  }),
  openingHours: nullable(attributed(openingHoursSchema)),
  amenities: t.Record(t.String(), attributed(amenityValue)),
  ratings: t.Optional(t.Object({ rating: attributed(t.Number()), reviewCount: attributed(t.Number()) })),
  popularity: t.Optional(attributed(t.Number({ description: '0 to 1.' }))),
  popularHours: t.Optional(attributed(openingHoursSchema)),
  tags: t.Optional(t.Record(t.String(), t.String(), { description: 'Raw OSM tags, for OSM places.' })),
  summary: t.Optional(nullable(t.String({ description: 'A short line from the tags, e.g. "6 bicycles · Covered".' }))),
  icon: t.Optional(iconSchema),
  brand: t.Optional(nullable(brandSchema)),
  timezone: t.Optional(t.String({ description: 'IANA timezone, e.g. `America/New_York`.' })),
  sources: t.Array(sourceReferenceSchema),
  lastUpdated: t.String(),
  createdAt: t.String(),
}, loose)

export const widgetResponseSchema = t.Object({
  type: t.Enum(WidgetType),
  data: attributed(t.Unknown({ description: 'Shaped by the widget type.' })),
  sources: t.Array(sourceReferenceSchema),
})

export const arrivalPointsSchema = t.Object({
  parent: nullable(placeSchema),
  places: t.Array(placeSchema),
})

const streetImagerySchema = t.Object({
  imageId: t.String(),
  thumbUrl: t.String({ description: 'About 1024 px wide.' }),
  isPano: t.Boolean(),
  capturedAt: t.Optional(t.Number({ description: 'Epoch milliseconds.' })),
  compassAngle: t.Optional(t.Number({ description: 'Camera heading in degrees.' })),
  lat: t.Number(),
  lng: t.Number(),
  distanceMeters: t.Optional(t.Number()),
})
inSync<InSync<typeof streetImagerySchema, StreetImageryPreview>>()

export const streetImageryResponseSchema = t.Object({
  preview: nullable(streetImagerySchema),
})

const moneySchema = t.Object({ amount: t.Number(), currency: t.String() })

const stayOfferSchema = t.Object({
  seller: t.String(),
  logo: nullable(t.String()),
  official: t.Boolean({ description: "The hotel's own site." }),
  featured: t.Boolean(),
  bookHere: t.Boolean({ description: "Sold through Parchment's booking partner." }),
  nightly: nullable(moneySchema),
  total: nullable(moneySchema),
  freeCancellation: t.Boolean(),
  url: t.String(),
})
inSync<InSync<typeof stayOfferSchema, StayOffer>>()

export const stayOffersResponseSchema = t.Object({
  offers: nullable(t.Object({ offers: t.Array(stayOfferSchema) })),
})

const listingSummarySchema = t.Object({
  id: t.String(),
  name: nullable(t.String()),
  address: nullable(t.String()),
  distance: nullable(t.Number({ description: 'Metres from the place.' })),
  url: t.Optional(nullable(t.String())),
})
inSync<InSync<typeof listingSummarySchema, ListingSummary>>()

const providerListingSchema = t.Object({
  provider: t.String(),
  listing: nullable(listingSummarySchema),
  confirmed: t.Boolean(),
  searchable: t.Boolean(),
  acceptsUrl: t.Boolean(),
})
inSync<InSync<typeof providerListingSchema, ProviderListing>>()

export const listingsResponseSchema = t.Object({ listings: t.Array(providerListingSchema) })
export const listingCandidatesResponseSchema = t.Object({ candidates: t.Array(listingSummarySchema) })

export const bookingVenuesSchema = t.Object({
  venues: t.Record(t.String(), t.String(), { description: 'Venue id on each booking site, keyed by provider.' }),
  unlisted: t.Array(t.String(), { description: 'Booking sites a person marked as not listing the place.' }),
})

export const mapLinkSchema = t.Object({
  intent: literals(['place', 'directions']),
  lat: t.Optional(t.Number()),
  lng: t.Optional(t.Number()),
  name: t.Optional(t.String({ description: "The place's name, when the link carries one." })),
  query: t.Optional(t.String({ description: 'Text to search for, when the link carries no coordinate.' })),
})
inSync<InSync<typeof mapLinkSchema, MapLink>>()

export { jsonResponse } from '../../types/api-response.types'
