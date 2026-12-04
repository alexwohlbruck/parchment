/**
 * What the library routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t, type TSchema } from 'elysia'
import type { TUnsafe } from '@sinclair/typebox'
import type { Serialized } from '../../types/wire.types'
import type { Bookmark, BookmarkWithCollections } from '../../types/library.types'
import type { Route } from '../../schema/routes.schema'
import type { Canvas } from '../../schema/canvases.schema'
import type { CanvasBody } from '../../types/canvas.types'
import type { CanvasSummary } from '../../services/library/canvases.service'
import type { Layer, LayerGroup } from '../../schema/layers.schema'
import { LAYER_TYPES, MAP_ENGINES } from '../../types/layers.types'

type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false
type InSync<Schema extends TSchema, Wire> = Same<Schema['static'], Serialized<Wire>>
const inSync = <_ extends true>() => undefined

const nullable = <S extends TSchema>(schema: S) => t.Union([schema, t.Null()])
const literals = <const V extends readonly string[]>(values: V) =>
  t.Unsafe<V[number]>(t.Union(values.map((value) => t.Literal(value))))
const timestamp = () => t.String({ format: 'date-time' })
const lngLat = () => t.Tuple([t.Number(), t.Number()], { description: '`[lng, lat]`' })

const scheme = literals(['server-key', 'user-e2ee'])
const resharingPolicy = literals(['owner-only', 'editors-can-share'])
const shareRole = literals(['viewer', 'editor'])
const iconPack = literals(['lucide', 'maki'])

const bookmarkFields = {
  id: t.String(),
  externalIds: t.Record(t.String(), t.String(), {
    description: 'Provider ids for the place, keyed by provider. Always has `osm`.',
  }),
  name: t.String(),
  address: nullable(t.String()),
  lat: t.Number(),
  lng: t.Number(),
  icon: t.String({ description: "The place's icon, set when the bookmark is created." }),
  iconPack,
  iconColor: t.String({ description: 'A theme colour name, or a hex colour on older bookmarks.' }),
  frequentType: nullable(literals(['home', 'work', 'school', 'custom'])),
  userId: t.String(),
  createdAt: timestamp(),
  updatedAt: timestamp(),
}

export const bookmarkSchema = t.Object(bookmarkFields)
inSync<InSync<typeof bookmarkSchema, Bookmark>>()

export const bookmarkWithCollectionsSchema = t.Object({
  ...bookmarkFields,
  collectionIds: t.Array(t.String(), { description: 'Most recently added first.' }),
})
inSync<InSync<typeof bookmarkWithCollectionsSchema, BookmarkWithCollections>>()

export const routeBodySchema = t.Object({
  waypoints: t.Array(
    t.Object({ lat: t.Number(), lng: t.Number(), name: t.Optional(t.String()) }),
  ),
  geometry: t.Array(lngLat()),
  elevation: t.Optional(t.Array(t.Number(), { description: 'Metres, one per `geometry` vertex.' })),
  name: t.Optional(t.String()),
  segments: t.Optional(
    t.Array(
      t.Object({
        mode: t.String(),
        geometry: t.Array(lngLat()),
        distance: t.Number(),
        duration: t.Number(),
      }),
    ),
  ),
  pathMode: t.Optional(literals(['snap', 'straight'])),
  stats: t.Optional(
    t.Object({
      distance: t.Number({ description: 'Metres.' }),
      duration: t.Number({ description: 'Seconds.' }),
      elevationGain: t.Optional(t.Number()),
      elevationLoss: t.Optional(t.Number()),
    }),
  ),
}, { additionalProperties: true })

export const routeSchema = t.Object({
  id: t.String(),
  userId: t.String(),
  mode: literals(['walking', 'cycling', 'driving']),
  scheme,
  resharingPolicy,
  isPublic: t.Boolean(),
  publicToken: nullable(t.String()),
  publicRole: nullable(shareRole),
  metadataEncrypted: nullable(t.String({ description: 'Name, description and icon, encrypted on the client.' })),
  metadataKeyVersion: t.Number(),
  body: nullable(routeBodySchema),
  distance: nullable(t.Number()),
  duration: nullable(t.Number()),
  elevationGain: nullable(t.Number()),
  elevationLoss: nullable(t.Number()),
  bodyEncrypted: nullable(t.String()),
  bodyNonce: nullable(t.String()),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
})
inSync<InSync<typeof routeSchema, Route>>()

const canvasSummaryFields = {
  id: t.String(),
  userId: t.String(),
  scheme,
  resharingPolicy,
  isPublic: t.Boolean(),
  publicToken: nullable(t.String()),
  publicRole: nullable(shareRole),
  name: nullable(t.String()),
  description: nullable(t.String()),
  icon: nullable(t.String()),
  iconColor: nullable(t.String()),
  metadataEncrypted: nullable(t.String()),
  metadataKeyVersion: t.Number(),
  futureCrdtFormatVersion: nullable(t.Number()),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
}

export const canvasSummarySchema = t.Object(canvasSummaryFields)
inSync<InSync<typeof canvasSummarySchema, CanvasSummary>>()

/** Checks only that the document has layers; the client owns the rest of its shape. */
export const canvasBodySchema = t.Object(
  { layers: t.Array(t.Record(t.String(), t.Unknown())) },
  {
    additionalProperties: true,
    description:
      'The canvas document for a `server-key` canvas: layers, annotations, groups, stacking order, camera and map settings. Stored as sent.',
  },
) as unknown as TUnsafe<CanvasBody>

export const canvasSchema = t.Object({
  ...canvasSummaryFields,
  body: nullable(canvasBodySchema),
  bodyEncrypted: nullable(t.String({ description: 'The same document, encrypted, for a `user-e2ee` canvas.' })),
})
inSync<InSync<typeof canvasSummarySchema, Omit<Canvas, 'body' | 'bodyEncrypted'>>>()

export const layerSchema = t.Object({
  id: t.String(),
  name: t.String(),
  type: literals(LAYER_TYPES),
  engine: t.Array(literals(MAP_ENGINES)),
  showInLayerSelector: t.Boolean(),
  visible: t.Boolean(),
  fadeBasemap: t.Boolean(),
  icon: nullable(t.String()),
  order: t.Number(),
  groupId: nullable(t.String()),
  configuration: t.Unknown({ description: 'A map style layer with its source inlined. Stored as sent.' }),
  isSubLayer: t.Boolean(),
  enabled: t.Boolean(),
  integrationId: nullable(t.String()),
  userId: t.String(),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
})
inSync<InSync<typeof layerSchema, Layer>>()

export const layerGroupSchema = t.Object({
  id: t.String(),
  name: t.String(),
  showInLayerSelector: t.Boolean(),
  visible: t.Boolean(),
  fadeBasemap: t.Boolean(),
  icon: nullable(t.String()),
  order: t.Number(),
  parentGroupId: nullable(t.String()),
  integrationId: nullable(t.String()),
  userId: t.String(),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
})
inSync<InSync<typeof layerGroupSchema, LayerGroup>>()

export { jsonResponse } from '../../types/api-response.types'
