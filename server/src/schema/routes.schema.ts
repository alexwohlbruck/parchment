import {
  pgTable,
  text,
  timestamp,
  jsonb,
  boolean,
  integer,
  doublePrecision,
  uniqueIndex,
  index,
} from 'drizzle-orm/pg-core'
import { sql } from 'drizzle-orm'
import { users } from './users.schema'
import type { ShareRole } from './shares.schema'
import type { CollectionScheme, ResharingPolicy } from './library.schema'
import type { InstructionModifier, InstructionType, RouteEdgeSegment } from '../types/unified-routing.types'

/**
 * Custom user-built routes (Apple-Maps-style "Create a Custom Route").
 *
 * The user drops waypoints; the routing engine snaps a path between them;
 * the result is saved with a name + description for later use (turn it into
 * directions, share, or — eventually — guided navigation).
 *
 * Storage model mirrors `collections` one-for-one:
 *
 *   - `metadataEncrypted` — name / description / icon / iconColor live in a
 *     per-route AES envelope (key = HKDF(seed, 'route:'+id)). ALWAYS
 *     encrypted, both schemes. The server never sees the plaintext name.
 *
 *   - `scheme` governs the *body* (waypoints + routed geometry + stats):
 *       'server-key' — body stored cleartext in `body` + the cleartext
 *         `distance` / `duration` / `elevation*` columns. Server can read it,
 *         so it powers list previews, sorting, and public-link sharing.
 *       'user-e2ee'  — body stored in `bodyEncrypted` + `bodyNonce` under
 *         the per-route content key. Server is blind; public links disallowed
 *         and the cleartext stat columns stay NULL.
 *
 * `mode`, `isPublic`, `scheme` stay cleartext because the client needs them
 * for list icons/filtering and the server needs them for access control —
 * exactly the same low-sensitivity leak collections already accept.
 */
export const routes = pgTable(
  'routes',
  {
    id: text('id').primaryKey().notNull(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),

    // Travel profile the path was snapped for. Drives the list icon and is
    // the default mode when the route is turned into directions.
    mode: text('mode')
      .$type<RouteMode>()
      .notNull()
      .default('walking'),

    // Encryption scheme — see file header. Shared with collections.
    scheme: text('scheme')
      .$type<CollectionScheme>()
      .notNull()
      .default('server-key'),
    resharingPolicy: text('resharing_policy')
      .$type<ResharingPolicy>()
      .notNull()
      .default('owner-only'),

    isPublic: boolean('is_public').default(false).notNull(),
    // Public-link share. Only valid for scheme='server-key' (server must be
    // able to read the body to render the shared view). Random base64url.
    publicToken: text('public_token'),
    publicRole: text('public_role').$type<ShareRole>(),

    // Always-encrypted display metadata (name / description / icon / color).
    metadataEncrypted: text('metadata_encrypted'),
    metadataKeyVersion: integer('metadata_key_version').notNull().default(1),

    // { waypoints: [{lat,lng,name?}], geometry: [[lng,lat], …],
    //   segments?: [...], pathMode } — null for user-e2ee routes.
    body: jsonb('body').$type<RouteBody>(),
    // Cleartext stats for previews / sorting (server-key only; NULL for
    // e2ee — the client renders those from the decrypted body instead).
    distance: doublePrecision('distance'),
    duration: doublePrecision('duration'),
    elevationGain: doublePrecision('elevation_gain'),
    elevationLoss: doublePrecision('elevation_loss'),

    bodyEncrypted: text('body_encrypted'),
    bodyNonce: text('body_nonce'),

    archivedAt: timestamp('archived_at'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [
    index('idx_routes_user').on(t.userId),
    // Partial unique — only enforce when a token is set, like collections.
    uniqueIndex('routes_public_token_uq')
      .on(t.publicToken)
      .where(sql`public_token IS NOT NULL`),
  ],
)

export type Route = typeof routes.$inferSelect
export type NewRoute = typeof routes.$inferInsert

export type RouteMode = 'walking' | 'cycling' | 'driving'
export type RoutePathMode = 'snap' | 'straight'

/** A point the user dropped, with an optional reverse-geocoded label. */
export interface RouteWaypoint {
  lat: number
  lng: number
  name?: string
  /** How the leg arriving at this point is drawn; absent means it follows roads. */
  pathMode?: RoutePathMode
}

export type RouteBicycleType = 'Road' | 'City' | 'Mountain'

/** What the rider asked the router for; each maps onto the engine's routing preferences. */
export interface RoutePreferences {
  bicycleType?: RouteBicycleType
  avoidHills?: boolean
  preferPaved?: boolean
}

export interface RouteStats {
  /** Metres. */
  distance: number
  /** Seconds. */
  duration: number
  /** Metres. */
  elevationGain?: number
  /** Metres. */
  elevationLoss?: number
}

/** A stretch of a leg with one surface, road class and slope, by metres from the leg's start. */
export type RouteEdge = Pick<
  RouteEdgeSegment,
  | 'startDistance'
  | 'endDistance'
  | 'surface'
  | 'roadClass'
  | 'averageSlope'
  | 'maxSlope'
  | 'bikeSuitability'
  | 'bikePriority'
  | 'bikeFacility'
  | 'getOffBike'
>

/** A turn on the cue sheet. */
export interface RouteCue {
  type: InstructionType
  modifier?: InstructionModifier
  exitNumber?: number
  text: string
  streetName?: string
  /** `[lng, lat]`. */
  coordinate: [number, number]
  /** Metres from the leg's start. */
  startDistance: number
}

/** One routed leg between two consecutive waypoints. */
export interface RouteSegment {
  mode: string
  /** `[lng, lat]` pairs. */
  geometry: Array<[number, number]>
  distance: number
  duration: number
  /** Absent on routes saved before analysis was kept. */
  edges?: RouteEdge[]
  cues?: RouteCue[]
}

/** Cleartext server-key body shape (also the decrypted shape for e2ee). */
export interface RouteBody {
  waypoints: RouteWaypoint[]
  /** The full path as `[lng, lat]` pairs. */
  geometry: Array<[number, number]>
  /** Metres, aligned by index to `geometry`. Present only when the engine returned it. */
  elevation?: number[]
  /** A name the server gave a route it built (Ask), until one is saved in the encrypted metadata. */
  name?: string
  segments?: RouteSegment[]
  pathMode?: RoutePathMode
  preferences?: RoutePreferences
  /** Embedded so e2ee previews work after decrypt. */
  stats?: RouteStats
}
