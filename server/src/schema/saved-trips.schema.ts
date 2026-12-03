import { pgTable, text, timestamp, integer, index } from 'drizzle-orm/pg-core'
import { users } from './users.schema'

/**
 * Planned trips the user saved to their library.
 *
 * Always end-to-end encrypted: a trip is a door-to-door record of where
 * someone goes and when, so the server only ever holds two envelopes keyed
 * per trip (HKDF(seed, 'trip:'+id) and 'trip-body:'+id). Sharing goes
 * through planned-trip snapshots, never through this table.
 */
export const savedTrips = pgTable(
  'saved_trips',
  {
    id: text('id').primaryKey().notNull(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    /** Name and other display fields. */
    metadataEncrypted: text('metadata_encrypted'),
    metadataKeyVersion: integer('metadata_key_version').notNull().default(1),
    /** The trip and its planning inputs. */
    bodyEncrypted: text('body_encrypted'),
    archivedAt: timestamp('archived_at'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [index('idx_saved_trips_user').on(t.userId)],
)

export type SavedTrip = typeof savedTrips.$inferSelect
export type NewSavedTrip = typeof savedTrips.$inferInsert
