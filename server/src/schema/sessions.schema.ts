import { type AnyPgColumn, index, pgTable, text, timestamp } from 'drizzle-orm/pg-core'
import { users } from './users.schema'

export const sessions = pgTable(
  'sessions',
  {
    id: text('id').primaryKey(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id),
    createdAt: timestamp('created_at').notNull().defaultNow(),
    expiresAt: timestamp('expires_at', {
      withTimezone: true,
      mode: 'date',
    }).notNull(),
    ipv4: text('ipv4'),
    userAgent: text('user_agent'),
    /** Set on a paired watch's session: ending the parent ends it too. */
    parentSessionId: text('parent_session_id').references((): AnyPgColumn => sessions.id, {
      onDelete: 'cascade',
    }),
    /** The watch's own device id, so signing it in again replaces its old session. */
    deviceId: text('device_id'),
  },
  (table) => [index('sessions_parent_session_id_idx').on(table.parentSessionId)],
)

export type Session = typeof sessions.$inferSelect
export type NewSession = typeof sessions.$inferInsert
