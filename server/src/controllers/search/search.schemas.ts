/** What the search and geocoding routes send, for the API reference. Documentation only: nothing validates against it. */

import { t } from 'elysia'
import { literals } from '../api-docs.schemas'
import { coordinatesSchema, placeSchema } from '../place/place.schemas'

const resultType = literals(['bookmark', 'place', 'current_location', 'category', 'brand', 'transit_route', 'transit_stop'])
const iconPack = literals(['lucide', 'maki'])

const categoryMetaSchema = t.Object({
  tags: t.Record(t.String(), t.String()),
  addTags: t.Optional(t.Record(t.String(), t.String())),
  geometry: t.Array(t.String()),
})

const brandMetaSchema = t.Object({
  brandKey: t.String(),
  name: t.String(),
  wikidata: t.Optional(t.String()),
  locationCount: t.Optional(t.Number()),
  category: t.Optional(t.String()),
  logoUrl: t.Optional(t.String()),
  lat: t.Optional(t.Number()),
  lng: t.Optional(t.Number()),
})

const transitLineSchema = t.Object({
  feedId: t.String(),
  routeId: t.String(),
  shortName: t.Optional(t.Union([t.String(), t.Null()])),
  longName: t.Optional(t.Union([t.String(), t.Null()])),
}, { additionalProperties: true })

const transitStopSchema = t.Object({
  feedId: t.String(),
  stopId: t.String(),
}, { additionalProperties: true })

const resultFields = {
  id: t.String(),
  type: resultType,
  title: t.String(),
  description: t.Optional(t.String()),
  icon: t.Optional(t.String()),
  iconPack: t.Optional(iconPack),
  iconCategory: t.Optional(t.String()),
  color: t.Optional(t.String()),
}

const searchResultSchema = t.Object({
  ...resultFields,
  metadata: t.Object({
    bookmark: t.Optional(t.Object({
      id: t.String(),
      frequentType: t.Optional(literals(['home', 'work', 'school', 'custom'])),
      iconColor: t.String(),
      address: t.Optional(t.String()),
      lat: t.Number(),
      lng: t.Number(),
      externalIds: t.Record(t.String(), t.String()),
    })),
    place: t.Optional(placeSchema),
    category: t.Optional(categoryMetaSchema),
    brand: t.Optional(brandMetaSchema),
    transitLine: t.Optional(transitLineSchema),
    transitStop: t.Optional(transitStopSchema),
  }),
})

const autocompleteResultSchema = t.Object({
  ...resultFields,
  lat: t.Optional(t.Number()),
  lng: t.Optional(t.Number()),
  category: t.Optional(categoryMetaSchema),
  brand: t.Optional(brandMetaSchema),
  transitLine: t.Optional(transitLineSchema),
  transitStop: t.Optional(transitStopSchema),
  arrivalPresetId: t.Optional(t.String({ description: 'Preset of a place large enough to hold precise destinations.' })),
})

const namedId = t.Object({ id: t.String(), name: t.String() })

const queryIntentSchema = t.Object({
  intent: literals(['lookup', 'browse', 'ask']),
  category: t.Optional(namedId),
  attributes: t.Optional(t.Array(namedId)),
  tags: t.Optional(t.Record(t.String(), t.String())),
  openNow: t.Optional(t.Boolean()),
  openUntil: t.Optional(t.String({ description: '`HH:mm` on the place\'s own clock.' })),
  openAt: t.Optional(t.String({ description: '`HH:mm` on the place\'s own clock.' })),
  residual: t.String({ description: 'Words no rule or category accounted for.' }),
})

export const searchResponseSchema = t.Union([
  t.Object({
    query: t.String(),
    results: t.Array(searchResultSchema),
    totalCount: t.Number(),
    match: t.Optional(t.String({ description: 'The id of the one result the query clearly means.' })),
    intent: queryIntentSchema,
  }, { title: 'Full search' }),
  t.Object({
    query: t.String(),
    results: t.Array(autocompleteResultSchema),
    totalCount: t.Number(),
    intent: queryIntentSchema,
  }, { title: 'Autocomplete' }),
])

export const alongRouteResponseSchema = t.Object({
  results: t.Array(t.Object({
    place: placeSchema,
    alongDistance: t.Number({ description: 'Metres ahead along the route.' }),
    detourSeconds: t.Union([t.Number(), t.Null()]),
  })),
})

const fieldDefinitionSchema = t.Object({
  id: t.String(),
  key: t.String(),
  type: t.String(),
  label: t.String(),
  placeholder: t.Optional(t.String()),
  options: t.Optional(t.Record(t.String(), t.Union([t.String(), t.Object({ title: t.String() })]))),
  primary: t.Optional(t.Boolean()),
  reference: t.Optional(t.Object({ key: t.String(), value: t.Optional(t.String()) })),
})

const trailSchema = t.Object({
  value: t.Object({
    length: t.Number({ description: 'Metres.' }),
    ascent: t.Union([t.Number(), t.Null()], { description: 'Metres climbed, or null when the route does not say.' }),
  }),
}, { description: 'On `group/trails` results that are trails.' })

export const categorySearchResponseSchema = t.Object({
  presetId: t.String(),
  results: t.Array(t.Composite([placeSchema, t.Object({ trail: t.Optional(trailSchema) })])),
  fieldDefinitions: t.Array(fieldDefinitionSchema),
  hasMore: t.Boolean({ description: 'A full page came back, so another may follow.' }),
  executedAt: t.String({ format: 'date-time' }),
})

export const brandSearchResponseSchema = t.Object({
  brandKey: t.String(),
  brand: t.Object({
    brandKey: t.String(),
    name: t.String(),
    wikidata: t.Union([t.String(), t.Null()]),
    locationCount: t.Union([t.Number(), t.Null()]),
    category: t.Union([t.String(), t.Null()]),
    logoUrl: t.Optional(t.String()),
    description: t.Optional(t.String()),
  }),
  results: t.Array(placeSchema),
  totalCount: t.Number(),
  executedAt: t.String({ format: 'date-time' }),
})

export const categoryPaletteResponseSchema = t.Object({
  palette: t.Array(t.Object({
    id: t.String(),
    label: t.String(),
    colors: t.Object({ light: t.String(), dark: t.String() }),
  })),
})

export const placeTypeLabelsResponseSchema = t.Object({
  labels: t.Record(t.String(), t.String(), { description: 'Place type name by icon name.' }),
})

export const categorySchema = t.Object({
  id: t.String(),
  type: t.Literal('category'),
  name: t.String(),
  description: t.Optional(t.String()),
  icon: t.Optional(t.String()),
  iconName: t.Optional(t.String()),
  iconPack: t.Optional(iconPack),
  iconCategory: t.Optional(t.String()),
  color: t.Optional(t.String()),
  tags: t.Record(t.String(), t.String()),
  tagSets: t.Optional(t.Array(t.Record(t.String(), t.String()), { description: 'Browsed instead of `tags` when present.' })),
  addTags: t.Optional(t.Record(t.String(), t.String())),
  geometry: t.Array(t.String()),
  fields: t.Optional(t.Array(t.String())),
  searchable: t.Boolean(),
  aliases: t.Optional(t.Array(t.String())),
})

const alongRouteCategorySchema = t.Composite([
  categorySchema,
  t.Object({ shortName: t.String({ description: 'A few words that fit a chip, in sentence case, such as "Gas".' }) }),
])

export const alongRouteCategoriesResponseSchema = t.Object({
  driving: t.Array(alongRouteCategorySchema),
  cycling: t.Array(alongRouteCategorySchema),
  walking: t.Array(alongRouteCategorySchema),
})

export const categoriesResponseSchema = t.Object({
  categories: t.Array(categorySchema),
  totalCount: t.Number(),
})

const geocodeFields = {
  results: t.Array(placeSchema),
  count: t.Number(),
  integration: t.String({ description: 'The geocoding integration that answered.' }),
}

export const forwardGeocodeResponseSchema = t.Object({ query: t.String(), ...geocodeFields })
export const reverseGeocodeResponseSchema = t.Object({ coordinates: coordinatesSchema, ...geocodeFields })

export { jsonResponse } from '../../types/api-response.types'
