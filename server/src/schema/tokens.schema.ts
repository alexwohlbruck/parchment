import { pgTable, text, timestamp, pgEnum, boolean, integer } from 'drizzle-orm/pg-core'
import { users } from './users.schema'
import { sql } from 'drizzle-orm'

export const tokenType = pgEnum('token_type', ['otp', 'token'])

export const tokens = pgTable('tokens', {
  id: text('id').primaryKey(),
  userId: text('user_id')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  type: tokenType('type').notNull(),
  ephemeral: boolean('ephemeral').default(false),
  value: text('value'),
  hash: text('hash'),
  /** Wrong guesses made against this token while it was live. */
  attempts: integer('attempts').notNull().default(0),
  expires: timestamp('expires')
    .notNull()
    .default(sql`now() + interval '15 minute'`),
  createdAt: timestamp('created_at').notNull().defaultNow(),
})

export type Token = typeof tokens.$inferSelect
export type NewToken = typeof tokens.$inferInsert
