/**
 * DB-backed tests for devices: who becomes primary, what a primary change
 * drops, and what removal takes with it.
 */

import { describe, test, expect, beforeAll, afterAll, beforeEach } from 'bun:test'
import { and, eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { sessions } from '../../schema/sessions.schema'
import { devices } from '../../schema/devices.schema'
import { pushTokens } from '../../schema/push-tokens.schema'
import { encryptedLocations, locationSharingSettings } from '../../schema/location.schema'
import { generateId } from '../../lib/id'
import {
  makePrimary,
  registerDevice,
  removeDevice,
  reportLocation,
} from './devices.service'
import { savePushToken, sweepStalePushTokens, PUSH_TOKEN_MAX_IDLE_MS } from '../push/push-tokens.service'
import { onRequestSharers, setNotifyOnLook } from '../location/location-settings.service'
import { resetUserIdentity } from '../identity/identity-reset.service'

const RUN = Math.random().toString(36).slice(2, 8)
const userId = generateId()
const otherUserId = generateId()
const phone = `phone-${RUN}-0000`
const ipad = `ipad-${RUN}-00000`

async function newSession(owner = userId) {
  const id = generateId()
  await db.insert(sessions).values({ id, userId: owner, expiresAt: new Date(Date.now() + 86_400_000) })
  return id
}

const register = (sessionId: string, deviceId: string, owner = userId) =>
  registerDevice(owner, sessionId, { deviceId, platform: 'ios', formFactor: 'phone' })

beforeAll(async () => {
  await db.insert(users).values([
    { id: userId, email: `dev${RUN}@parchment.test`, alias: `dev${RUN}` },
    { id: otherUserId, email: `oth${RUN}@parchment.test`, alias: `oth${RUN}` },
  ])
})

beforeEach(async () => {
  await db.delete(devices).where(inArray(devices.userId, [userId, otherUserId]))
  await db.delete(sessions).where(inArray(sessions.userId, [userId, otherUserId]))
  await db.delete(encryptedLocations).where(eq(encryptedLocations.userId, userId))
  await db.delete(locationSharingSettings).where(eq(locationSharingSettings.userId, userId))
})

afterAll(async () => {
  await db.delete(devices).where(inArray(devices.userId, [userId, otherUserId]))
  await db.delete(sessions).where(inArray(sessions.userId, [userId, otherUserId]))
  await db.delete(users).where(inArray(users.id, [userId, otherUserId]))
})

describe('watches', () => {
  const watch = `watch-${RUN}-0000`
  const registerWatch = (sessionId: string) =>
    registerDevice(userId, sessionId, { deviceId: watch, platform: 'wearos', formFactor: 'watch' })

  test('a first device that is a watch never claims primary', async () => {
    const { row, becamePrimary } = await registerWatch(await newSession())
    expect(becamePrimary).toBe(false)
    expect(row.isPrimary).toBe(false)
  })

  test('a watch can neither become primary nor report a location', async () => {
    const session = await newSession()
    await registerWatch(session)
    expect(await makePrimary(userId, session)).toBe('watch')
    expect(await reportLocation(userId, session, 'cipher', '2026-01-01T00:00:00.000Z')).toBe('watch')
  })
})

describe('primary transitions', () => {
  test('the first device claims primary; the second does not', async () => {
    expect((await register(await newSession(), phone)).becamePrimary).toBe(true)
    expect((await register(await newSession(), ipad)).becamePrimary).toBe(false)
  })

  test('re-registering never claims primary, even with none left', async () => {
    const phoneSession = await newSession()
    const ipadSession = await newSession()
    await register(phoneSession, phone)
    await register(ipadSession, ipad)
    await removeDevice(userId, phone)

    const { row } = await register(ipadSession, ipad)
    expect(row.isPrimary).toBe(false)
  })

  test('making a device primary moves the flag and drops held friend locations', async () => {
    await register(await newSession(), phone)
    const ipadSession = await newSession()
    await register(ipadSession, ipad)
    await db.insert(encryptedLocations).values({
      id: generateId(),
      userId,
      forFriendHandle: 'friend@parchment.test',
      encryptedLocation: 'cipher',
      nonce: '2026-01-01T00:00:00.000Z',
    })

    const primary = await makePrimary(userId, ipadSession)

    expect(primary).toMatchObject({ id: ipad })
    const flags = await db
      .select({ id: devices.id, isPrimary: devices.isPrimary })
      .from(devices)
      .where(eq(devices.userId, userId))
    expect(flags.filter((d) => d.isPrimary).map((d) => d.id)).toEqual([ipad])
    expect(await db.select().from(encryptedLocations).where(eq(encryptedLocations.userId, userId))).toEqual([])
  })

  test('the database refuses a second primary', async () => {
    await register(await newSession(), phone)
    await register(await newSession(), ipad)
    await expect(
      db.update(devices).set({ isPrimary: true }).where(and(eq(devices.userId, userId), eq(devices.id, ipad))).execute(),
    ).rejects.toThrow()
  })
})

describe('sessions', () => {
  test('a device seen under a new session signs the old one out', async () => {
    const first = await newSession()
    await register(first, phone)
    const second = await newSession()
    const { row } = await register(second, phone)

    expect(row.sessionId).toBe(second)
    expect(await db.select().from(sessions).where(eq(sessions.id, first))).toEqual([])
  })

  test('removing a device ends its session and deletes its push tokens', async () => {
    const session = await newSession()
    await register(session, phone)
    await savePushToken(userId, phone, { kind: 'apns', token: `tok-${RUN}`, capabilities: [] })

    expect(await removeDevice(userId, phone)).toBe(true)

    expect(await db.select().from(sessions).where(eq(sessions.id, session))).toEqual([])
    expect(await db.select().from(pushTokens).where(eq(pushTokens.token, `tok-${RUN}`))).toEqual([])
  })
})

describe('own-device reports', () => {
  test('a report must be newer than the last one', async () => {
    const session = await newSession()
    await register(session, phone)
    expect(await reportLocation(userId, session, 'c1', '2026-01-02T03:04:05.000Z')).toBe('stored')
    expect(await reportLocation(userId, session, 'c0', '2026-01-02T03:04:05.000Z')).toBe('replayed')
    expect(await reportLocation(userId, session, 'c2', '2026-01-02T03:04:06.000Z')).toBe('stored')
  })

  test('a session with no device cannot report', async () => {
    expect(await reportLocation(userId, await newSession(), 'c', '2026-01-01T00:00:00.000Z')).toBe('no-device')
  })

  test('identity reset clears names and reports but keeps the device', async () => {
    const session = await newSession()
    await registerDevice(userId, session, {
      deviceId: phone,
      platform: 'ios',
      formFactor: 'phone',
      encryptedInfo: 'sealed-name',
    })
    await reportLocation(userId, session, 'sealed-location', '2026-01-02T03:04:05.000Z')

    await resetUserIdentity(userId)

    const [row] = await db.select().from(devices).where(eq(devices.userId, userId))
    expect(row.encryptedInfo).toBeNull()
    expect(row.encryptedLocation).toBeNull()
    expect(row.isPrimary).toBe(true)
  })
})

describe('push tokens', () => {
  test('a token registered on another user moves to the new device', async () => {
    await register(await newSession(), phone)
    await register(await newSession(otherUserId), ipad, otherUserId)
    const token = `moving-${RUN}`
    await savePushToken(userId, phone, { kind: 'fcm', token, capabilities: ['locate'] })
    await savePushToken(otherUserId, ipad, { kind: 'fcm', token, capabilities: [] })

    const rows = await db.select().from(pushTokens).where(eq(pushTokens.token, token))
    expect(rows.map((r) => r.userId)).toEqual([otherUserId])
  })

  test('tokens idle for 60 days are swept', async () => {
    await register(await newSession(), phone)
    await savePushToken(userId, phone, { kind: 'apns', token: `old-${RUN}`, capabilities: [] })
    await db
      .update(pushTokens)
      .set({ updatedAt: new Date(Date.now() - PUSH_TOKEN_MAX_IDLE_MS - 1_000) })
      .where(eq(pushTokens.token, `old-${RUN}`))

    expect(await sweepStalePushTokens()).toBeGreaterThanOrEqual(1)
    expect(await db.select().from(pushTokens).where(eq(pushTokens.token, `old-${RUN}`))).toEqual([])
  })
})

describe('notify on look', () => {
  test('turning it on deletes every location held for friends', async () => {
    await db.insert(encryptedLocations).values({
      id: generateId(),
      userId,
      forFriendHandle: 'friend@parchment.test',
      encryptedLocation: 'cipher',
      nonce: '2026-01-01T00:00:00.000Z',
    })

    expect(await setNotifyOnLook(userId, true)).toBe(true)
    expect(await db.select().from(encryptedLocations).where(eq(encryptedLocations.userId, userId))).toEqual([])
    expect(await setNotifyOnLook(userId, true)).toBe(false)
  })

  test('only sharers with the flag and an active share count as on request', async () => {
    await setNotifyOnLook(userId, true)
    expect((await onRequestSharers('nobody@parchment.test', [userId])).size).toBe(0)
  })
})
