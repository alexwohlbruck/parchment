import { index, pgTable, text, timestamp } from 'drizzle-orm/pg-core'
import { sessions } from './sessions.schema'
import type { DeviceCodeStatus } from '../lib/auth/device-code'
import type { CompanionPlatform } from '../lib/auth/companion-device'

/** A watch signing in with a code (RFC 8628): it polls with the device code while someone enters the user code. */
export const deviceCodes = pgTable(
  'device_codes',
  {
    deviceCodeHash: text('device_code_hash').primaryKey(),
    userCode: text('user_code').notNull().unique(),
    platform: text('platform').$type<CompanionPlatform>().notNull(),
    model: text('model').notNull(),
    deviceId: text('device_id').notNull(),
    status: text('status').$type<DeviceCodeStatus>().notNull().default('pending'),
    approvedSessionId: text('approved_session_id').references(() => sessions.id, { onDelete: 'cascade' }),
    lastPolledAt: timestamp('last_polled_at'),
    createdAt: timestamp('created_at').notNull().defaultNow(),
    expiresAt: timestamp('expires_at').notNull(),
  },
  (table) => [index('device_codes_expires_at_idx').on(table.expiresAt)],
)

export type DeviceCode = typeof deviceCodes.$inferSelect
