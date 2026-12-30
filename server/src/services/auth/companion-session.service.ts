import { and, eq, isNotNull } from 'drizzle-orm'
import { db } from '../../db'
import { lucia } from '../../lucia'
import { sessions } from '../../schema/sessions.schema'
import { companionDevice, companionUserAgent, type CompanionDevice } from '../../lib/auth/companion-device'
import { publicSessionId } from '../../lib/auth/public-session-id'
import { endSessions } from './user-sessions.service'

export interface CompanionSessionInput extends CompanionDevice {
  deviceId: string
  appVersion?: string
}

export interface CompanionSessionGrant {
  token: string
  expiresAt: Date
  sessionId: string
}

/**
 * Whether this session may sign a watch in: a full session of the user's own,
 * not itself a watch's (paired or signed in on its own). Scoped API and OAuth
 * tokens have no session row.
 */
async function canParent(userId: string, parentSessionId: string): Promise<boolean> {
  const [parent] = await db
    .select({ userId: sessions.userId, parentSessionId: sessions.parentSessionId, userAgent: sessions.userAgent })
    .from(sessions)
    .where(eq(sessions.id, parentSessionId))
  return parent?.userId === userId && parent.parentSessionId === null && !companionDevice(parent.userAgent)
}

/** A session for a paired watch, child of the caller's; replaces any earlier one for the same watch. */
export async function createCompanionSession(
  userId: string,
  parentSessionId: string,
  input: CompanionSessionInput,
): Promise<CompanionSessionGrant | null> {
  if (!(await canParent(userId, parentSessionId))) return null

  const previous = await db
    .select({ id: sessions.id })
    .from(sessions)
    .where(
      and(
        eq(sessions.userId, userId),
        eq(sessions.deviceId, input.deviceId),
        isNotNull(sessions.parentSessionId),
      ),
    )
  await endSessions(previous.map((row) => row.id))

  const session = await lucia.createSession(userId, {
    parentSessionId,
    deviceId: input.deviceId,
    userAgent: companionUserAgent(input),
  })
  return { token: session.id, expiresAt: session.expiresAt, sessionId: publicSessionId(session.id) }
}
