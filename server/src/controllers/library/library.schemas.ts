/**
 * What the library routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import type { TUnsafe } from '@sinclair/typebox'
import { inSync, literals, nullable, timestamp, type InSync } from '../api-docs.schemas'
import type {
  Bookmark,
  BookmarkWithCollections,
  Collection,
  CollectionForUser,
  CollectionWithAccess,
  PublicLink,
  SharedCollection,
} from '../../types/library.types'
import type { EncryptedPoint } from '../../schema/library.schema'
import type { SavedTrip } from '../../schema/saved-trips.schema'
import type { Route, RouteCue, RouteEdge } from '../../schema/routes.schema'
import { INSTRUCTION_MODIFIERS, INSTRUCTION_TYPES, SURFACE_CATEGORIES } from '../../types/unified-routing.types'
import type { Canvas } from '../../schema/canvases.schema'
import type { CanvasBody } from '../../types/canvas.types'
import type { CanvasSummary } from '../../services/library/canvases.service'
import type { setCollectionArchived } from '../../services/library/collections.service'
import type { ImportNoteOutcome } from '../../services/library/import.service'
import type { DefaultLayerUserState, Layer, LayerGroup } from '../../schema/layers.schema'
import type { DefaultLayerGroupTemplate, DefaultLayerTemplate } from '../../types/layers.types'
import { LAYER_TYPES, MAP_ENGINES } from '../../types/layers.types'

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

const routeEdgeSchema = t.Object({
  startDistance: t.Number({ description: 'Metres from the start of the leg.' }),
  endDistance: t.Number({ description: 'Metres from the start of the leg.' }),
  surface: t.Optional(literals(SURFACE_CATEGORIES)),
  roadClass: t.Optional(t.String()),
  averageSlope: t.Optional(t.Number({ description: 'Percent, positive uphill.' })),
  maxSlope: t.Optional(t.Number({ description: 'Percent, positive uphill.' })),
  bikeSuitability: t.Optional(t.Number({ description: '0–100 comfort score.' })),
  bikePriority: t.Optional(t.Number()),
  bikeFacility: t.Optional(t.String()),
  getOffBike: t.Optional(t.Boolean()),
})
inSync<InSync<typeof routeEdgeSchema, RouteEdge>>()

const routeCueSchema = t.Object({
  type: literals(INSTRUCTION_TYPES),
  modifier: t.Optional(literals(INSTRUCTION_MODIFIERS)),
  exitNumber: t.Optional(t.Number()),
  text: t.String(),
  streetName: t.Optional(t.String()),
  coordinate: lngLat(),
  startDistance: t.Number({ description: 'Metres from the start of the leg.' }),
})
inSync<InSync<typeof routeCueSchema, RouteCue>>()

export const routeBodySchema = t.Object({
  waypoints: t.Array(
    t.Object({
      lat: t.Number(),
      lng: t.Number(),
      name: t.Optional(t.String()),
      pathMode: t.Optional(literals(['snap', 'straight'])),
    }, { description: '`pathMode` is how the leg arriving at this point is drawn; absent means it follows roads.' }),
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
        edges: t.Optional(t.Array(routeEdgeSchema, {
          description: 'Surface, road class and slope along the leg, merged where neighbours match.',
        })),
        cues: t.Optional(t.Array(routeCueSchema, { description: 'Turn-by-turn cue sheet for the leg.' })),
      }),
    ),
  ),
  pathMode: t.Optional(literals(['snap', 'straight'])),
  preferences: t.Optional(
    t.Object({
      bicycleType: t.Optional(literals(['Road', 'City', 'Mountain'])),
      avoidHills: t.Optional(t.Boolean()),
      preferPaved: t.Optional(t.Boolean({ description: 'Cycling only.' })),
    }, { description: 'What the route was planned for; replayed whenever it is re-routed.' }),
  ),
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

const collectionFields = {
  id: t.String(),
  userId: t.String(),
  isPublic: t.Boolean(),
  isSensitive: t.Boolean({ description: 'Deprecated: read `scheme`.', deprecated: true }),
  scheme,
  resharingPolicy,
  publicToken: nullable(t.String()),
  publicRole: nullable(shareRole),
  name: nullable(t.String()),
  description: nullable(t.String()),
  icon: nullable(t.String()),
  iconPack: nullable(iconPack),
  iconColor: nullable(t.String()),
  metadataEncrypted: nullable(t.String({ description: 'Name, description and icon, encrypted on the client.' })),
  metadataKeyVersion: t.Number(),
  createdAt: timestamp(),
  updatedAt: timestamp(),
}

const collectionForUserFields = {
  ...collectionFields,
  archivedAt: nullable(timestamp()),
}

const shareEnvelopeFields = {
  shareEnvelope: t.Object(
    { encryptedData: t.String(), nonce: t.String() },
    { description: "The collection's metadata, sealed to the caller by the sender." },
  ),
  senderHandle: t.String(),
}

export const collectionSchema = t.Object(collectionFields)
inSync<InSync<typeof collectionSchema, Collection>>()

export const collectionForUserSchema = t.Object(collectionForUserFields)
inSync<InSync<typeof collectionForUserSchema, CollectionForUser>>()

export const sharedCollectionSchema = t.Object({
  ...collectionForUserFields,
  role: shareRole,
  ...shareEnvelopeFields,
})
inSync<InSync<typeof sharedCollectionSchema, SharedCollection>>()

export const collectionWithBookmarksSchema = t.Object({
  ...collectionForUserFields,
  role: literals(['owner', 'viewer', 'editor']),
  shareEnvelope: t.Optional(shareEnvelopeFields.shareEnvelope),
  senderHandle: t.Optional(shareEnvelopeFields.senderHandle),
  bookmarks: t.Array(bookmarkSchema, { description: 'Empty for a `user-e2ee` collection: read its encrypted points.' }),
})
inSync<InSync<typeof collectionWithBookmarksSchema, CollectionWithAccess & { bookmarks: Bookmark[] }>>()

export const collectionArchiveSchema = t.Object({
  id: t.String(),
  archivedAt: nullable(timestamp()),
})
inSync<InSync<typeof collectionArchiveSchema, NonNullable<Awaited<ReturnType<typeof setCollectionArchived>>>>>()

export const publicLinkSchema = t.Object({
  publicToken: t.String(),
  publicRole: literals(['viewer']),
})
inSync<InSync<typeof publicLinkSchema, PublicLink>>()

export const encryptedPointSchema = t.Object({
  id: t.String(),
  collectionId: t.String(),
  userId: t.String({ description: "The collection owner's id." }),
  encryptedData: t.String({ description: 'The point, encrypted on the client.' }),
  nonce: t.String(),
  createdAt: timestamp(),
  updatedAt: timestamp(),
})
inSync<InSync<typeof encryptedPointSchema, EncryptedPoint>>()

export const savedTripSchema = t.Object({
  id: t.String(),
  userId: t.String(),
  metadataEncrypted: nullable(t.String({ description: 'Name and other display fields, encrypted on the client.' })),
  metadataKeyVersion: t.Number(),
  bodyEncrypted: nullable(t.String({ description: 'The trip and its planning inputs, encrypted on the client.' })),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
})
inSync<InSync<typeof savedTripSchema, SavedTrip>>()

export const importNotesSchema = t.Object({
  outcomes: t.Array(literals(['noted', 'mapped', 'already-noted', 'no-account', 'failed']), {
    description: 'One per place, in request order.',
  }),
})
inSync<InSync<typeof importNotesSchema, { outcomes: ImportNoteOutcome[] }>>()

export const defaultLayerUserStateSchema = t.Object({
  userId: t.String(),
  templateId: t.String(),
  type: literals(['layer', 'group']),
  hidden: nullable(t.Boolean()),
  visible: nullable(t.Boolean()),
  order: nullable(t.Number()),
  enabled: nullable(t.Boolean()),
  showInLayerSelector: nullable(t.Boolean()),
  groupId: nullable(t.String()),
  parentGroupId: nullable(t.String()),
  archivedAt: nullable(timestamp()),
  createdAt: timestamp(),
  updatedAt: timestamp(),
}, { description: "The caller's overrides on one default template; null keeps the template's value." })
inSync<InSync<typeof defaultLayerUserStateSchema, DefaultLayerUserState>>()

const templateFields = {
  templateId: t.String(),
  name: t.String(),
  description: t.Optional(t.String()),
  installedByDefault: t.Optional(t.Boolean({ description: 'Whether a fresh library includes it. Absent means true.' })),
  showInLayerSelector: t.Boolean(),
  visible: t.Boolean(),
  fadeBasemap: t.Optional(t.Boolean()),
  icon: t.Optional(nullable(t.String())),
  order: t.Number(),
  integrationId: t.Optional(nullable(t.String())),
}

export const defaultLayerTemplateSchema = t.Object({
  ...templateFields,
  type: literals(LAYER_TYPES),
  engine: t.Optional(t.Array(literals(MAP_ENGINES))),
  groupId: nullable(t.String()),
  configuration: t.Unknown({ description: 'A map style layer with its source inlined, proxy urls resolved.' }),
  isSubLayer: t.Boolean(),
})
inSync<InSync<typeof defaultLayerTemplateSchema, DefaultLayerTemplate>>()

export const defaultLayerGroupTemplateSchema = t.Object({
  ...templateFields,
  basemapGroup: t.Optional(t.String({ description: 'A group of basemap layers this group switches on with itself.' })),
  parentGroupId: t.Optional(nullable(t.String())),
})
inSync<InSync<typeof defaultLayerGroupTemplateSchema, DefaultLayerGroupTemplate>>()

export { jsonResponse } from '../../types/api-response.types'
