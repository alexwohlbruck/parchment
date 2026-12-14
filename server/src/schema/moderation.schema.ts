import { index, jsonb, pgTable, text, timestamp, uniqueIndex } from 'drizzle-orm/pg-core'
import { users } from './users.schema'
import type {
  ReportContentType,
  ReportContext,
  ReportReason,
  ReportStatus,
} from '../types/moderation.types'

export const contentReports = pgTable(
  'content_reports',
  {
    id: text('id').primaryKey(),
    /** Nulled when the reporter deletes their account, so the report outlives them. */
    reporterId: text('reporter_id').references(() => users.id, { onDelete: 'set null' }),
    contentType: text('content_type').$type<ReportContentType>().notNull(),
    contentId: text('content_id').notNull(),
    authorKey: text('author_key'),
    reason: text('reason').$type<ReportReason>().notNull(),
    details: text('details'),
    context: jsonb('context').$type<ReportContext>().notNull().default({}),
    status: text('status').$type<ReportStatus>().notNull().default('open'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    resolvedAt: timestamp('resolved_at'),
    resolvedBy: text('resolved_by').references(() => users.id, { onDelete: 'set null' }),
  },
  (t) => [index('content_reports_status_idx').on(t.status, t.createdAt)],
)

export const userBlocks = pgTable(
  'user_blocks',
  {
    id: text('id').primaryKey(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    authorKey: text('author_key').notNull(),
    label: text('label').notNull(),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [uniqueIndex('user_blocks_user_author_uq').on(t.userId, t.authorKey)],
)

export type ContentReportRow = typeof contentReports.$inferSelect
export type UserBlockRow = typeof userBlocks.$inferSelect
