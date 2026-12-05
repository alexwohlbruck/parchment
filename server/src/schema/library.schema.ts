import {
  pgTable,
  text,
  timestamp,
  jsonb,
  boolean,
  integer,
  primaryKey,
  uniqueIndex,
} from 'drizzle-orm/pg-core'
import { sql } from 'drizzle-orm'
import { users } from './users.schema'
import { pointGeometry, spatialIndex, trigramIndex } from './spatial-helpers'
import type { ShareRole } from './shares.schema'

/**
 * Which encryption scheme a shareable resource (today: a collection) uses.
 *
 *   - 'server-key' — bookmarks stored cleartext in the `bookmarks` table
 *     with server-side indexes. Server can read; public links are allowed.
 *   - 'user-e2ee' — points stored in `encrypted_points` under a per-
 *     collection AES key derived from the owner's seed. Server never reads
 *     cleartext. Public links disallowed.
 *
 * Mirrors the integration scheme concept in shape.
 */
export type CollectionScheme = 'server-key' | 'user-e2ee'

/**
 * Who can issue new shares on a collection besides the owner.
 *
 *   - 'owner-only' — only the owner can share / change permissions.
 *   - 'editors-can-share' — editors can invite others (subject to their
 *     own role). Viewers never can.
 */
export type ResharingPolicy = 'owner-only' | 'editors-can-share'

/** Which icon set an `icon` name is drawn from. */
export type IconPack = 'lucide' | 'maki'

/** A standalone bookmark's role: one of the fixed places, or a custom one. */
export type FrequentType = 'home' | 'work' | 'school' | 'custom'

export const bookmarks = pgTable(
  'bookmarks',
  {
    id: text('id').primaryKey().notNull(),
    externalIds: jsonb('external_ids').$type<Record<string, string>>().notNull(), // Store OSM ID and possibly other provider IDs
    name: text('name').notNull(),
    address: text('address'),
    geometry: pointGeometry('geometry').notNull(),
    // Icon/colour describe the bookmarked POI, not a user preference. They
    // are stamped from the place's resolved category when the bookmark is
    // created and never change after — there is no picker, and the update
    // path strips them. Collection lists render from these; the map instead
    // uses the parent collection's icon/colour, and frequents use the fixed
    // look assigned to their `frequentType`.
    icon: text('icon').notNull().default('map-pin'),
    // Which icon pack `icon` is drawn from. 'lucide' for the default
    // PascalCase set; 'maki' for the geographic POI glyphs sourced from
    // place categorization. Defaulting to 'lucide' keeps existing
    // bookmark rows rendering correctly during the rollout.
    iconPack: text('icon_pack').$type<IconPack>().notNull().default('lucide'),
    // A `ThemeColor` name (e.g. 'cobalt'), snapped from the category colour.
    // Older rows may hold a hex literal; render paths accept both.
    iconColor: text('icon_color').notNull().default('#F43F5E'),
    frequentType: text('preset_type').$type<FrequentType>(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => ({
    // TODO: Review indexes techniques, performance
    // Spatial index for geometry queries
    geometryIdx: spatialIndex('idx_bookmarks_geometry', table.geometry),
    // Trigram indexes for fuzzy text search using pg_trgm
    nameTrigramIdx: trigramIndex('idx_bookmarks_name_trgm', table.name),
    addressTrigramIdx: trigramIndex(
      'idx_bookmarks_address_trgm',
      table.address,
    ),
    presetTrigramIdx: trigramIndex(
      'idx_bookmarks_preset_trgm',
      table.frequentType,
    ),
  }),
)

/**
 * Collections (user-defined bookmark folders). `scheme` governs the whole
 * record, metadata as well as places:
 *
 *   'server-key' — name / description / icon / colour in the cleartext
 *     columns, places in `bookmarks`. `metadataEncrypted` is null, except on
 *     legacy rows the owner's client has not migrated yet.
 *   'user-e2ee'  — metadata in `metadataEncrypted` under the per-collection
 *     key, places in `encrypted_points`. The cleartext columns stay null.
 */
export const collections = pgTable(
  'collections',
  {
    id: text('id').primaryKey().notNull(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    isPublic: boolean('is_public').default(false).notNull(),
    // Deprecated: use `scheme` instead. Kept as a read mirror during
    // migration so old code paths continue to work. Both are kept in sync
    // until all reads are migrated; drop in a follow-up.
    isSensitive: boolean('is_sensitive').default(false).notNull(),
    // Encryption model picked at collection-creation time. Switches via the
    // explicit scheme-change flow; never flips silently.
    scheme: text('scheme')
      .$type<CollectionScheme>()
      .notNull()
      .default('server-key'),
    // Who besides the owner can issue new shares. Defaults to owner-only.
    resharingPolicy: text('resharing_policy')
      .$type<ResharingPolicy>()
      .notNull()
      .default('owner-only'),
    // When set, the collection has a public-link share. Tokens are random
    // 32-byte base64url strings. Only valid for scheme='server-key' —
    // server rejects public-link mint for user-e2ee. `publicRole` locks
    // the role anonymous visitors get; 'viewer' today, always.
    publicToken: text('public_token'),
    publicRole: text('public_role').$type<ShareRole>(),
    name: text('name'),
    description: text('description'),
    icon: text('icon'),
    iconPack: text('icon_pack').$type<IconPack>(),
    iconColor: text('icon_color'),
    metadataEncrypted: text('metadata_encrypted'),
    metadataKeyVersion: integer('metadata_key_version').notNull().default(1),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [
    // Partial unique — only enforce when a token is set. Unset columns
    // (NULL) are ignored, so lots of collections without public links
    // don't collide.
    uniqueIndex('collections_public_token_uq')
      .on(t.publicToken)
      .where(sql`public_token IS NOT NULL`),
  ],
)

export const bookmarksCollections = pgTable(
  'bookmarks_collections',
  {
    bookmarkId: text('bookmark_id')
      .notNull()
      .references(() => bookmarks.id, { onDelete: 'cascade' }),
    collectionId: text('collection_id')
      .notNull()
      .references(() => collections.id, { onDelete: 'cascade' }),
    addedAt: timestamp('added_at').defaultNow().notNull(),
  },
  (t) => ({
    pk: primaryKey({ columns: [t.bookmarkId, t.collectionId] }),
  }),
)

/**
 * Per-user, so a recipient can archive a collection shared with them without
 * hiding it from the owner or anyone else.
 */
export const collectionArchives = pgTable(
  'collection_archives',
  {
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    collectionId: text('collection_id')
      .notNull()
      .references(() => collections.id, { onDelete: 'cascade' }),
    archivedAt: timestamp('archived_at').defaultNow().notNull(),
  },
  (t) => ({
    pk: primaryKey({ columns: [t.userId, t.collectionId] }),
  }),
)

// Encrypted points for sensitive collections
// These are E2EE and cannot be searched server-side
export const encryptedPoints = pgTable('encrypted_points', {
  id: text('id').primaryKey().notNull(),
  collectionId: text('collection_id')
    .notNull()
    .references(() => collections.id, { onDelete: 'cascade' }),
  userId: text('user_id')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  encryptedData: text('encrypted_data').notNull(), // E2EE JSON with name, location, icon, etc.
  nonce: text('nonce').notNull(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
})

export type Bookmark = typeof bookmarks.$inferSelect
export type Collection = typeof collections.$inferSelect
export type BookmarkCollection = typeof bookmarksCollections.$inferSelect
export type EncryptedPoint = typeof encryptedPoints.$inferSelect
