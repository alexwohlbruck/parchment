import { afterAll, beforeAll, describe, expect, test } from 'bun:test'
import { eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { sessions } from '../../schema/sessions.schema'
import { generateId } from '../../lib/id'
import { publicSessionId } from '../../lib/auth/public-session-id'
import { createCompanionSession } from './companion-session.service'
import { listSessionSummaries, revokeSession, setSessionKeyScope } from './user-sessions.service'
import { createSession, destroySession } from './session.service'

const RUN = Math.random().toString(36).slice(2, 8)
const userId = generateId()
const otherUserId = generateId()
const watch = { platform: 'watchos' as const, model: 'Watch7,5', appVersion: '1.4.0', deviceId: crypto.randomUUID() }
const cookie = { auth_session: { path: '', remove() {} } } as never

async function phoneSession(owner = userId): Promise<string> {
  const id = `phone-${generateId()}`
  await db.insert(sessions).values({ id, userId: owner, expiresAt: new Date(Date.now() + 86_400_000) })
  return id
}

async function exists(sessionId: string): Promise<boolean> {
  const rows = await db.select({ id: sessions.id }).from(sessions).where(eq(sessions.id, sessionId))
  return rows.length === 1
}

beforeAll(async () => {
  await db.insert(users).values(
    [userId, otherUserId].map((id, index) => ({
      id,
      email: `watch-${index}-${RUN}@parchment.test`,
      alias: `watch_${index}_${RUN}`,
      signingKey: 'sig',
      encryptionKey: 'enc',
    })),
  )
})

afterAll(async () => {
  await db.delete(sessions).where(inArray(sessions.userId, [userId, otherUserId]))
  await db.delete(users).where(inArray(users.id, [userId, otherUserId]))
})

describe('createCompanionSession', () => {
  test("mints a 30-day child of the caller's session, listed as a watch", async () => {
    const parent = await phoneSession()
    const grant = await createCompanionSession(userId, parent, watch)

    expect(grant).not.toBeNull()
    const [row] = await db.select().from(sessions).where(eq(sessions.id, grant!.token))
    expect(row.parentSessionId).toBe(parent)
    expect(row.userAgent).toBe('Parchment/1.4.0 (watchOS; Watch7,5)')
    expect(grant!.sessionId).toBe(publicSessionId(grant!.token))
    const days = (grant!.expiresAt.getTime() - Date.now()) / 86_400_000
    expect(days).toBeGreaterThan(29.9)
    expect(days).toBeLessThanOrEqual(30)

    const listed = (await listSessionSummaries(userId, parent)).find((s) => s.id === grant!.sessionId)
    expect(listed).toMatchObject({ platform: 'watchos', model: 'Watch7,5', current: false })
    const phone = (await listSessionSummaries(userId, parent)).find((s) => s.current)
    expect(phone).toMatchObject({ platform: null, model: null })
  })

  test('refuses a parent that is missing, belongs to someone else, or is itself a watch', async () => {
    expect(await createCompanionSession(userId, 'no-such-session', watch)).toBeNull()
    expect(await createCompanionSession(userId, 'pat_scopedTokenSecret', watch)).toBeNull()
    expect(await createCompanionSession(userId, await phoneSession(otherUserId), watch)).toBeNull()

    const child = await createCompanionSession(userId, await phoneSession(), watch)
    expect(await createCompanionSession(userId, child!.token, { ...watch, deviceId: crypto.randomUUID() })).toBeNull()
  })

  test('a new session for the same watch replaces the old one', async () => {
    const deviceId = crypto.randomUUID()
    const first = await createCompanionSession(userId, await phoneSession(), { ...watch, deviceId })
    const second = await createCompanionSession(userId, await phoneSession(), { ...watch, deviceId })

    expect(await exists(first!.token)).toBe(false)
    expect(await exists(second!.token)).toBe(true)
  })
})

describe('ending the parent ends the watch', () => {
  test('revoking the phone session from Settings', async () => {
    const parent = await phoneSession()
    const child = await createCompanionSession(userId, parent, { ...watch, deviceId: crypto.randomUUID() })

    await revokeSession(userId, publicSessionId(parent))

    expect(await exists(parent)).toBe(false)
    expect(await exists(child!.token)).toBe(false)
  })

  test('signing the phone out', async () => {
    const parent = await phoneSession()
    const child = await createCompanionSession(userId, parent, { ...watch, deviceId: crypto.randomUUID() })

    await destroySession(parent, cookie)

    expect(await exists(child!.token)).toBe(false)
  })

  test('revoking the watch leaves the phone signed in', async () => {
    const parent = await phoneSession()
    const child = await createCompanionSession(userId, parent, { ...watch, deviceId: crypto.randomUUID() })

    await revokeSession(userId, child!.sessionId)

    expect(await exists(child!.token)).toBe(false)
    expect(await exists(parent)).toBe(true)
  })
})

describe('a watch signing in on its own', () => {
  const standalone = { platform: 'wearos' as const, model: 'Pixel Watch 3', deviceId: crypto.randomUUID() }
  const signIn = (transport?: string) => {
    const set = { status: 200 } as { status: number; cookie?: unknown }
    const headers = { 'user-agent': 'okhttp', ...(transport && { 'x-session-transport': transport }) }
    return createSession(userId, { set, headers } as never, standalone).then((session) => ({ session, set }))
  }

  test('is listed as that watch, gets no cookie, and replaces its earlier session', async () => {
    const first = await signIn('bearer')
    const { session, set } = await signIn('bearer')

    expect(set.cookie).toBeUndefined()
    expect(await exists(first.session.id)).toBe(false)
    const listed = (await listSessionSummaries(userId, null)).find((s) => s.id === publicSessionId(session.id))
    expect(listed).toMatchObject({ platform: 'wearos', model: 'Pixel Watch 3' })
  })

  test("can't sign a paired watch in", async () => {
    const { session } = await signIn('bearer')
    expect(await createCompanionSession(userId, session.id, watch)).toBeNull()
  })
})

describe('setSessionKeyScope', () => {
  test("lists a watch holding read keys, and clears it when they're wiped", async () => {
    const parent = await phoneSession()
    const grant = await createCompanionSession(userId, parent, { ...watch, deviceId: crypto.randomUUID() })
    const listed = async () => (await listSessionSummaries(userId, parent)).find((s) => s.id === grant!.sessionId)

    expect(await listed()).toMatchObject({ keyScope: null })
    expect(await setSessionKeyScope(grant!.token, 'watch-read')).toBe(true)
    expect(await listed()).toMatchObject({ keyScope: 'watch-read' })
    expect(await setSessionKeyScope(grant!.token, null)).toBe(true)
    expect(await listed()).toMatchObject({ keyScope: null })
  })

  test("refuses a session that isn't a watch's", async () => {
    const phone = await phoneSession()
    expect(await setSessionKeyScope(phone, 'watch-read')).toBe(false)
    const [row] = await db.select({ keyScope: sessions.keyScope }).from(sessions).where(eq(sessions.id, phone))
    expect(row.keyScope).toBeNull()
  })
})
