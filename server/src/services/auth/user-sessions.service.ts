import { and, desc, eq } from 'drizzle-orm'
import { db } from '../../db'
import { sessions } from '../../schema/sessions.schema'
import { publicSessionId } from '../../lib/auth/public-session-id'
import type { SessionSummary } from '../../types/auth.types'
import { closeSessions } from '../realtime/registry.service'
import { forgetSessionDevices } from '../devices/devices.service'

/** A user's sessions, newest first, identified by a hash rather than the token. */
export async function listSessionSummaries(
  userId: string,
  currentSessionId: string | null | undefined,
): Promise<SessionSummary[]> {
  const rows = await db
    .select()
    .from(sessions)
    .where(eq(sessions.userId, userId))
    .orderBy(desc(sessions.createdAt))
  return rows.map(({ id, createdAt, expiresAt, ipv4, userAgent }) => ({
    id: publicSessionId(id),
    current: id === currentSessionId,
    createdAt,
    expiresAt,
    ipv4,
    userAgent,
  }))
}

/** Ends the session with this public id if it is one of the user's; otherwise does nothing. */
export async function revokeSession(userId: string, publicId: string): Promise<void> {
  const rows = await db
    .select({ id: sessions.id })
    .from(sessions)
    .where(eq(sessions.userId, userId))
  const target = rows.find((row) => publicSessionId(row.id) === publicId)
  if (!target) return

  await forgetSessionDevices([target.id])
  await db
    .delete(sessions)
    .where(and(eq(sessions.id, target.id), eq(sessions.userId, userId)))
  closeSessions([target.id])
}
