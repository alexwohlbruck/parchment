import {
  pgTable,
  text,
  timestamp,
  boolean,
  integer,
  index,
  unique,
} from 'drizzle-orm/pg-core'
import { users } from './users.schema'

export const userEncryptionKeys = pgTable('user_encryption_key', {
  id: text('id').primaryKey(),
  userId: text('user_id')
    .references(() => users.id, { onDelete: 'cascade' })
    .notNull()
    .unique(),
  publicKey: text('public_key').notNull(), // Ed25519 public key (base64-encoded)
  keyVersion: integer('key_version').default(1).notNull(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
})

export type UserEncryptionKey = typeof userEncryptionKeys.$inferSelect
export type NewUserEncryptionKey = typeof userEncryptionKeys.$inferInsert

export const locationSharingConfig = pgTable(
  'location_sharing_config',
  {
    id: text('id').primaryKey(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    friendHandle: text('friend_handle').notNull(), // bob@other.com
    enabled: boolean('enabled').default(true).notNull(),
    expiresAt: timestamp('expires_at'), // Null shares until turned off
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [
    unique('unique_location_config').on(table.userId, table.friendHandle),
    index('idx_location_config_user').on(table.userId),
  ],
)

export type LocationSharingConfig = typeof locationSharingConfig.$inferSelect
export type NewLocationSharingConfig = typeof locationSharingConfig.$inferInsert

export const encryptedLocations = pgTable(
  'encrypted_locations',
  {
    id: text('id').primaryKey(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    forFriendHandle: text('for_friend_handle').notNull(), // Recipient's handle
    encryptedLocation: text('encrypted_location').notNull(), // E2EE with friend's shared secret
    nonce: text('nonce').notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [
    unique('unique_encrypted_location').on(table.userId, table.forFriendHandle),
    index('idx_encrypted_location_user').on(table.userId),
  ],
)

export type EncryptedLocation = typeof encryptedLocations.$inferSelect
export type NewEncryptedLocation = typeof encryptedLocations.$inferInsert

export const locationSharingSettings = pgTable('location_sharing_settings', {
  userId: text('user_id')
    .primaryKey()
    .references(() => users.id, { onDelete: 'cascade' }),
  notifyOnLook: boolean('notify_on_look').default(false).notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
})

export type LocationSharingSettings = typeof locationSharingSettings.$inferSelect
