import { integer, pgTable, text, timestamp, uniqueIndex, index } from 'drizzle-orm/pg-core'

/**
 * Server-signed "account deleted" notices waiting to reach peer servers.
 * No foreign key to `users`: rows must outlive the account they announce.
 */
export const accountDeletionNotices = pgTable(
  'account_deletion_notices',
  {
    id: text('id').primaryKey(),
    handle: text('handle').notNull(),
    peerDomain: text('peer_domain').notNull(),
    attempts: integer('attempts').notNull().default(0),
    nextAttemptAt: timestamp('next_attempt_at').defaultNow().notNull(),
    lastError: text('last_error'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [
    uniqueIndex('account_deletion_notices_handle_peer_uq').on(t.handle, t.peerDomain),
    index('account_deletion_notices_next_attempt_idx').on(t.nextAttemptAt),
  ],
)

export type AccountDeletionNotice = typeof accountDeletionNotices.$inferSelect
