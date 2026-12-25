import { Context } from 'elysia'
import { lucia } from '../../lucia'
import { eq, and, ne } from 'drizzle-orm'
import { db } from '../../db'
import { User } from '../../schema/users.schema'
import { sessions } from '../../schema/sessions.schema'
import { rotateAllForUser } from '../identity/device-wrap-secrets.service'
import { forgetUserDevices } from '../devices/devices.service'
import { endSessions } from './user-sessions.service'
import { closeUserConnections } from '../realtime/registry.service'
import { companionUserAgent, type CompanionDevice } from '../../lib/auth/companion-device'

/** A watch signing in on its own: its session is marked as the watch's and replaces any earlier one for it. */
export interface WatchSignIn extends CompanionDevice {
  deviceId: string
}

/**
 * Create a new session for a user, sign in. A client that sends `Authorization` or
 * `X-Session-Transport: bearer` gets no cookie, only the token in the body.
 */
export async function createSession(
  userId: User['id'],
  { set, headers }: { set: Context['set']; headers: Context['headers'] },
  watch?: WatchSignIn | null,
) {
  if (watch) await endWatchSessions(userId, watch.deviceId)
  const session = await lucia.createSession(
    userId,
    watch ? { deviceId: watch.deviceId, userAgent: companionUserAgent(watch) } : {},
  )

  const wantsCookie = !headers['authorization'] && headers['x-session-transport'] !== 'bearer'
  if (wantsCookie) {
    const sessionCookie = lucia.createSessionCookie(session.id)
    set.cookie = {
      auth_session: {
        value: sessionCookie.value,
        ...sessionCookie.attributes,
      },
    }
  }

  set.status = 201
  if (watch) return session

  // TODO: Set ip address
  await db
    .update(sessions)
    .set({
      userAgent: headers ? headers['user-agent'] || '' : '',
    })
    .where(eq(sessions.id, session.id))
    .returning()

  return session
}

async function endWatchSessions(userId: string, deviceId: string) {
  const previous = await db
    .select({ id: sessions.id })
    .from(sessions)
    .where(and(eq(sessions.userId, userId), eq(sessions.deviceId, deviceId)))
  await endSessions(previous.map((row) => row.id))
}

/** Ends the session the request signed in with, whether it came as a cookie or a bearer token. */
export async function destroySession(
  sessionId: string | null,
  cookie: Context['cookie'],
) {
  if (sessionId) await endSessions([sessionId])
  const sessionCookie = cookie['auth_session']
  sessionCookie.path = '/'
  sessionCookie.remove()
}

/**
 * Sign out of every device: destroy every session row owned by this user,
 * then rotate every per-device wrap secret so any seed envelope cached in
 * `localStorage` on any of the user's devices fails AEAD on next open
 * and is forced back through the unlock flow.
 *
 * Order matters: delete sessions first so in-flight tabs can no longer
 * refetch the new wrap secret with their old auth, then rotate.
 */
export async function destroyAllSessions(userId: User['id']) {
  await forgetUserDevices(userId)
  await db.delete(sessions).where(eq(sessions.userId, userId))
  closeUserConnections(userId)
  await rotateAllForUser(userId)
}

/**
 * Sign out of every device EXCEPT the one making the request. Deletes
 * every other session row and rotates every other device's wrap secret,
 * while leaving the current session + current device's wrap secret
 * intact so the caller doesn't lose access to its own identity.
 *
 * `currentSessionId` comes from the authenticated session; the client
 * tells us its `deviceId` so we can exempt its wrap secret from the
 * rotation (wrap secrets are keyed by deviceId, not sessionId).
 */
export async function destroyOtherSessions(
  userId: User['id'],
  currentSessionId: string,
  currentDeviceId: string,
) {
  await forgetUserDevices(userId, currentSessionId)
  await db
    .delete(sessions)
    .where(and(eq(sessions.userId, userId), ne(sessions.id, currentSessionId)))
  closeUserConnections(userId, { exceptSessionId: currentSessionId })
  await rotateAllForUser(userId, { excludeDeviceId: currentDeviceId })
}
