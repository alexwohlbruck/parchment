import { sql } from 'drizzle-orm'
import {
  pgTable,
  text,
  timestamp,
  foreignKey,
  unique,
} from 'drizzle-orm/pg-core'
import { devices } from './devices.schema'

export const pushTokens = pgTable(
  'push_tokens',
  {
    id: text('id').primaryKey(),
    userId: text('user_id').notNull(),
    deviceId: text('device_id').notNull(),
    kind: text('kind').$type<'apns-location' | 'apns' | 'fcm'>().notNull(),
    token: text('token').notNull(),
    environment: text('environment').$type<'sandbox' | 'production'>(),
    capabilities: text('capabilities')
      .array()
      .notNull()
      .default(sql`'{}'::text[]`),
    locale: text('locale'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [
    foreignKey({
      columns: [table.userId, table.deviceId],
      foreignColumns: [devices.userId, devices.id],
      name: 'push_tokens_device_fk',
    }).onDelete('cascade'),
    unique('push_tokens_kind_token').on(table.kind, table.token),
    unique('push_tokens_device_kind').on(
      table.userId,
      table.deviceId,
      table.kind,
    ),
  ],
)

export type PushTokenRow = typeof pushTokens.$inferSelect
