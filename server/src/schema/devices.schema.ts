import { sql } from 'drizzle-orm'
import {
  pgTable,
  text,
  timestamp,
  boolean,
  primaryKey,
  uniqueIndex,
} from 'drizzle-orm/pg-core'
import { users } from './users.schema'
import type { DeviceFormFactor, DevicePlatform } from '../types/devices.types'
import { sessions } from './sessions.schema'

export const devices = pgTable(
  'devices',
  {
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    id: text('id').notNull(),
    sessionId: text('session_id')
      .notNull()
      .references(() => sessions.id, { onDelete: 'cascade' }),
    platform: text('platform').$type<DevicePlatform>().notNull(),
    formFactor: text('form_factor').$type<DeviceFormFactor>().notNull(),
    appVersion: text('app_version'),
    osVersion: text('os_version'),
    encryptedInfo: text('encrypted_info'),
    encryptedLocation: text('encrypted_location'),
    locationNonce: text('location_nonce'),
    locationUpdatedAt: timestamp('location_updated_at'),
    isPrimary: boolean('is_primary').default(false).notNull(),
    lastSeenAt: timestamp('last_seen_at'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [
    primaryKey({ columns: [table.userId, table.id] }),
    uniqueIndex('devices_one_primary')
      .on(table.userId)
      .where(sql`${table.isPrimary}`),
    uniqueIndex('devices_session').on(table.sessionId),
  ],
)

export type DeviceRow = typeof devices.$inferSelect
export type NewDeviceRow = typeof devices.$inferInsert
