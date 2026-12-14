import { and, count, desc, eq, sql, type SQL } from 'drizzle-orm'
import type { AnyPgColumn } from 'drizzle-orm/pg-core'
import { db } from '../../db'
import { contentReports, userBlocks } from '../../schema/moderation.schema'
import { users } from '../../schema/users.schema'
import { generateId } from '../../lib/id'
import { notifyAdminsOfReport } from './report-notifications.service'
import { contentKey, type AuthorKey } from '../../lib/moderation/author-key'
import type {
  ContentReport,
  ReportContentType,
  ReportContext,
  ReportReason,
  ReportStatus,
  UserBlock,
} from '../../types/moderation.types'

export interface NewReport {
  contentType: ReportContentType
  contentId: string
  authorKey?: string
  reason: ReportReason
  details?: string
  context?: ReportContext
}

export async function createReport(reporterId: string, report: NewReport): Promise<{ id: string }> {
  const id = generateId()
  await db.insert(contentReports).values({
    id,
    reporterId,
    contentType: report.contentType,
    contentId: report.contentId,
    authorKey: report.authorKey ?? null,
    reason: report.reason,
    details: report.details?.trim() || null,
    context: report.context ?? {},
  })
  void notifyAdminsOfReport(report)
  return { id }
}

export async function listReports(query: { status?: ReportStatus; page?: number; limit?: number }) {
  const limit = Math.min(100, Math.max(1, query.limit ?? 50))
  const page = Math.max(1, query.page ?? 1)
  const where = query.status ? eq(contentReports.status, query.status) : undefined

  const [{ total }] = await db.select({ total: count() }).from(contentReports).where(where)
  const rows = await db
    .select({ report: contentReports, reporterEmail: users.email })
    .from(contentReports)
    .leftJoin(users, eq(users.id, contentReports.reporterId))
    .where(where)
    .orderBy(desc(contentReports.createdAt))
    .limit(limit)
    .offset((page - 1) * limit)

  const data: ContentReport[] = rows.map(({ report, reporterEmail }) => ({
    id: report.id,
    reporterId: report.reporterId,
    reporterEmail,
    contentType: report.contentType,
    contentId: report.contentId,
    authorKey: report.authorKey,
    reason: report.reason,
    details: report.details,
    context: report.context,
    status: report.status,
    createdAt: report.createdAt,
    resolvedAt: report.resolvedAt,
  }))
  return { data, total, page, limit }
}

export async function setReportStatus(id: string, status: ReportStatus, moderatorId: string) {
  const [row] = await db
    .update(contentReports)
    .set({
      status,
      resolvedAt: status === 'open' ? null : new Date(),
      resolvedBy: status === 'open' ? null : moderatorId,
    })
    .where(eq(contentReports.id, id))
    .returning({ id: contentReports.id })
  return !!row
}

export async function listBlocks(userId: string): Promise<UserBlock[]> {
  return db
    .select({
      id: userBlocks.id,
      authorKey: userBlocks.authorKey,
      label: userBlocks.label,
      createdAt: userBlocks.createdAt,
    })
    .from(userBlocks)
    .where(eq(userBlocks.userId, userId))
    .orderBy(desc(userBlocks.createdAt))
}

export async function addBlock(userId: string, authorKey: AuthorKey, label: string): Promise<UserBlock> {
  const [row] = await db
    .insert(userBlocks)
    .values({ id: generateId(), userId, authorKey, label })
    .onConflictDoUpdate({
      target: [userBlocks.userId, userBlocks.authorKey],
      set: { label },
    })
    .returning({
      id: userBlocks.id,
      authorKey: userBlocks.authorKey,
      label: userBlocks.label,
      createdAt: userBlocks.createdAt,
    })
  return row
}

export async function removeBlock(userId: string, id: string): Promise<boolean> {
  const rows = await db
    .delete(userBlocks)
    .where(and(eq(userBlocks.userId, userId), eq(userBlocks.id, id)))
    .returning({ id: userBlocks.id })
  return rows.length > 0
}

export async function blockedAuthorKeys(userId: string): Promise<Set<AuthorKey>> {
  const rows = await db
    .select({ authorKey: userBlocks.authorKey })
    .from(userBlocks)
    .where(eq(userBlocks.userId, userId))
  return new Set(rows.map((r) => r.authorKey))
}

/** Content the user reported, as `contentKey`s, so it stays hidden from them. */
export async function reportedContentKeys(userId: string): Promise<Set<string>> {
  const rows = await db
    .select({ contentType: contentReports.contentType, contentId: contentReports.contentId })
    .from(contentReports)
    .where(eq(contentReports.reporterId, userId))
  return new Set(rows.map((r) => contentKey(r.contentType, r.contentId)))
}

/** SQL condition: `handleColumn` is not a Parchment user `userId` has blocked or reported. */
export function handleNotBlockedBy(userId: string, handleColumn: AnyPgColumn): SQL {
  return sql`NOT EXISTS (SELECT 1 FROM ${userBlocks} WHERE ${userBlocks.userId} = ${userId} AND ${userBlocks.authorKey} = 'parchment:' || lower(${handleColumn}))
    AND NOT EXISTS (SELECT 1 FROM ${contentReports} WHERE ${contentReports.reporterId} = ${userId} AND ${contentReports.contentType} = 'user' AND lower(${contentReports.contentId}) = lower(${handleColumn}))`
}
