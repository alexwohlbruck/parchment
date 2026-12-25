import { desc, eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { sessions } from '../../schema/sessions.schema'
import { publicSessionId } from '../../lib/auth/public-session-id'
import type { SessionKeyScope, SessionSummary } from '../../types/auth.types'
import { companionDevice } from '../../lib/auth/companion-device'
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
  return rows.map(({ id, createdAt, expiresAt, ipv4, userAgent, keyScope }) => {
    const watch = companionDevice(userAgent)
    return {
      id: publicSessionId(id),
      current: id === currentSessionId,
      createdAt,
      expiresAt,
      ipv4,
      userAgent,
      platform: watch?.platform ?? null,
      model: watch?.model ?? null,
      keyScope: watch ? keyScope : null,
    }
  })
}

/** Ends the session with this public id if it is one of the user's; otherwise does nothing. */
export async function revokeSession(userId: string, publicId: string): Promise<void> {
  const rows = await db
    .select({ id: sessions.id })
    .from(sessions)
    .where(eq(sessions.userId, userId))
  const target = rows.find((row) => publicSessionId(row.id) === publicId)
  if (!target) return

  await endSessions([target.id])
}

/** Ends these sessions and the watch sessions they signed in, closing every socket they hold. */
export async function endSessions(sessionIds: string[]): Promise<void> {
  if (sessionIds.length === 0) return
  const children = await db
    .select({ id: sessions.id })
    .from(sessions)
    .where(inArray(sessions.parentSessionId, sessionIds))
  const ended = [...sessionIds, ...children.map((child) => child.id)]
  await forgetSessionDevices(ended)
  await db.delete(sessions).where(inArray(sessions.id, sessionIds))
  closeSessions(ended)
}

/** Records whether this watch session holds read keys. False for any session that isn't a watch's. */
export async function setSessionKeyScope(sessionId: string, scope: SessionKeyScope | null): Promise<boolean> {
  const [row] = await db
    .select({ userAgent: sessions.userAgent })
    .from(sessions)
    .where(eq(sessions.id, sessionId))
  if (!companionDevice(row?.userAgent)) return false
  await db.update(sessions).set({ keyScope: scope }).where(eq(sessions.id, sessionId))
  return true
}
