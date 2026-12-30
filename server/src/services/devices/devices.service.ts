import { and, eq, inArray, ne } from 'drizzle-orm'
import { db } from '../../db'
import { devices, type DeviceRow } from '../../schema/devices.schema'
import { sessions } from '../../schema/sessions.schema'
import { encryptedLocations } from '../../schema/location.schema'
import { isNonceNewer } from '../../lib/location/location-nonce'
import { closeSessions } from '../realtime/registry.service'
import { emit } from '../realtime/emit'
import { pushTokens } from '../../schema/push-tokens.schema'
import { sendWithTokens } from '../push/push.service'
import { logger } from '../../lib/logger'
import type {
  Device,
  DeviceFormFactor,
  DevicePlatform,
} from '../../types/devices.types'

export interface RegisterDeviceInput {
  deviceId: string
  platform: DevicePlatform
  formFactor: DeviceFormFactor
  appVersion?: string | null
  osVersion?: string | null
  encryptedInfo?: string | null
}

export function toDevice(row: DeviceRow, currentSessionId?: string | null): Device {
  return {
    id: row.id,
    platform: row.platform,
    formFactor: row.formFactor,
    appVersion: row.appVersion,
    osVersion: row.osVersion,
    encryptedInfo: row.encryptedInfo,
    encryptedLocation: row.encryptedLocation,
    locationNonce: row.locationNonce,
    locationUpdatedAt: row.locationUpdatedAt,
    isPrimary: row.isPrimary,
    lastSeenAt: row.lastSeenAt,
    isCurrent: !!currentSessionId && row.sessionId === currentSessionId,
  }
}

function emitUpdated(row: DeviceRow) {
  emit.user('device:updated', toDevice(row), row.userId)
}

function emitRemoved(rows: DeviceRow[]) {
  for (const row of rows) {
    emit.user('device:removed', { deviceId: row.id }, row.userId)
    if (row.isPrimary) emit.user('device:primary-changed', { primaryDeviceId: null }, row.userId)
  }
}

export async function listDevices(userId: string): Promise<DeviceRow[]> {
  return db.select().from(devices).where(eq(devices.userId, userId))
}

export async function getDevice(userId: string, deviceId: string): Promise<DeviceRow | null> {
  const [row] = await db
    .select()
    .from(devices)
    .where(and(eq(devices.userId, userId), eq(devices.id, deviceId)))
    .limit(1)
  return row ?? null
}

export async function deviceForSession(sessionId: string): Promise<DeviceRow | null> {
  const [row] = await db.select().from(devices).where(eq(devices.sessionId, sessionId)).limit(1)
  return row ?? null
}

export async function primaryDevice(userId: string): Promise<DeviceRow | null> {
  const [row] = await db
    .select()
    .from(devices)
    .where(and(eq(devices.userId, userId), eq(devices.isPrimary, true)))
    .limit(1)
  return row ?? null
}

/**
 * Bind the calling session to this device, creating it on first launch. Only
 * a new row may claim primary, and only while the user has none. A device
 * seen under an older session signs that session out.
 */
export async function registerDevice(
  userId: string,
  sessionId: string,
  input: RegisterDeviceInput,
): Promise<{ row: DeviceRow; becamePrimary: boolean }> {
  const now = new Date()
  const fields = {
    sessionId,
    platform: input.platform,
    formFactor: input.formFactor,
    appVersion: input.appVersion ?? null,
    osVersion: input.osVersion ?? null,
    updatedAt: now,
  }

  const displaced = await db
    .delete(devices)
    .where(and(eq(devices.sessionId, sessionId), ne(devices.id, input.deviceId)))
    .returning()
  emitRemoved(displaced)

  const existing = await getDevice(userId, input.deviceId)
  if (existing) {
    const [row] = await db
      .update(devices)
      .set({ ...fields, encryptedInfo: input.encryptedInfo ?? existing.encryptedInfo })
      .where(and(eq(devices.userId, userId), eq(devices.id, input.deviceId)))
      .returning()
    if (existing.sessionId !== sessionId) {
      await db
        .delete(sessions)
        .where(and(eq(sessions.id, existing.sessionId), eq(sessions.userId, userId)))
      closeSessions([existing.sessionId])
    }
    emitUpdated(row)
    return { row, becamePrimary: false }
  }

  const values = {
    ...fields,
    userId,
    id: input.deviceId,
    encryptedInfo: input.encryptedInfo ?? null,
  }
  // The partial unique index settles a race between two first devices.
  const claimed = await db
    .insert(devices)
    .values({ ...values, isPrimary: input.formFactor !== 'watch' && !(await primaryDevice(userId)) })
    .onConflictDoNothing()
    .returning()
  const row =
    claimed[0] ??
    (await db.insert(devices).values(values).onConflictDoNothing().returning())[0] ??
    (await getDevice(userId, input.deviceId))
  if (!row) throw new Error('Device registration lost a race it could not recover from')

  emitUpdated(row)
  if (row.isPrimary) emit.user('device:primary-changed', { primaryDeviceId: row.id }, userId)
  return { row, becamePrimary: row.isPrimary }
}

/**
 * Make the calling session's device the primary. Friends' held locations
 * are dropped without `location:cleared`, so markers stay put until the new
 * primary's first update, which a fresh replay nonce clock can't refuse.
 */
export async function makePrimary(
  userId: string,
  sessionId: string,
): Promise<DeviceRow | 'watch' | null> {
  const device = await deviceForSession(sessionId)
  if (!device || device.userId !== userId) return null
  if (device.formFactor === 'watch') return 'watch'
  if (device.isPrimary) return device

  const { previous, current } = await db.transaction(async (tx) => {
    const previous = await tx
      .update(devices)
      .set({ isPrimary: false, updatedAt: new Date() })
      .where(and(eq(devices.userId, userId), eq(devices.isPrimary, true)))
      .returning()
    const [current] = await tx
      .update(devices)
      .set({ isPrimary: true, updatedAt: new Date() })
      .where(and(eq(devices.userId, userId), eq(devices.id, device.id)))
      .returning()
    await tx.delete(encryptedLocations).where(eq(encryptedLocations.userId, userId))
    return { previous, current }
  })

  for (const row of [...previous, current]) emitUpdated(row)
  emit.user('device:primary-changed', { primaryDeviceId: current.id }, userId)
  return current
}

/** Remove one of the user's devices and sign it out. */
export async function removeDevice(userId: string, deviceId: string): Promise<boolean> {
  const device = await getDevice(userId, deviceId)
  if (!device) return false
  const revoked = await watchesToTell([device])
  await db
    .delete(sessions)
    .where(and(eq(sessions.id, device.sessionId), eq(sessions.userId, userId)))
  closeSessions([device.sessionId])
  emitRemoved([device])
  tellRevoked(revoked)
  return true
}

/** Forget the calling session's device before it signs out. */
export async function removeCurrentDevice(userId: string, sessionId: string): Promise<boolean> {
  const removed = await db
    .delete(devices)
    .where(and(eq(devices.userId, userId), eq(devices.sessionId, sessionId)))
    .returning()
  emitRemoved(removed)
  return removed.length > 0
}

/** Call before deleting sessions so their devices' removal reaches the user's other sessions. */
export async function forgetSessionDevices(sessionIds: string[]): Promise<void> {
  if (sessionIds.length === 0) return
  const where = inArray(devices.sessionId, sessionIds)
  const revoked = await watchesToTell(await db.select().from(devices).where(where))
  const removed = await db.delete(devices).where(where).returning()
  emitRemoved(removed)
  tellRevoked(revoked)
}

/** As `forgetSessionDevices`, for every session of the user but one. */
export async function forgetUserDevices(userId: string, exceptSessionId?: string): Promise<void> {
  const where = exceptSessionId
    ? and(eq(devices.userId, userId), ne(devices.sessionId, exceptSessionId))
    : eq(devices.userId, userId)
  const revoked = await watchesToTell(await db.select().from(devices).where(where))
  const removed = await db.delete(devices).where(where).returning()
  emitRemoved(removed)
  tellRevoked(revoked)
}

type RevokedWatch = { device: DeviceRow; tokens: (typeof pushTokens.$inferSelect)[] }

/** A watch's push tokens, read before its row (and with it the tokens) is deleted. */
async function watchesToTell(rows: DeviceRow[]): Promise<RevokedWatch[]> {
  const watches = rows.filter((row) => row.formFactor === 'watch')
  if (watches.length === 0) return []
  const tokens = await db
    .select()
    .from(pushTokens)
    .where(inArray(pushTokens.deviceId, watches.map((w) => w.id)))
  return watches.map((device) => ({
    device,
    tokens: tokens.filter((t) => t.userId === device.userId && t.deviceId === device.id),
  }))
}

/** A silent `sessionRevoked` push, so a closed watch app wipes itself at once. */
function tellRevoked(watches: RevokedWatch[]) {
  for (const { device, tokens } of watches) {
    void sendWithTokens(device, tokens, { type: 'sessionRevoked' }).catch((err) =>
      logger.warn({ err: (err as Error).message }, 'sessionRevoked push failed'),
    )
  }
}

export type ReportResult = 'stored' | 'replayed' | 'no-device' | 'watch'

export async function reportLocation(
  userId: string,
  sessionId: string,
  encryptedLocation: string,
  nonce: string,
): Promise<ReportResult> {
  const device = await deviceForSession(sessionId)
  if (!device || device.userId !== userId) return 'no-device'
  if (device.formFactor === 'watch') return 'watch'
  if (device.locationNonce && !isNonceNewer(nonce, device.locationNonce)) return 'replayed'

  const now = new Date()
  const [row] = await db
    .update(devices)
    .set({
      encryptedLocation,
      locationNonce: nonce,
      locationUpdatedAt: now,
      lastSeenAt: now,
      updatedAt: now,
    })
    .where(and(eq(devices.userId, userId), eq(devices.id, device.id)))
    .returning()
  emitUpdated(row)
  return 'stored'
}

const LAST_SEEN_RESOLUTION_MS = 5 * 60_000
const lastSeenWrites = new Map<string, number>()

/** Records that a device was seen, at most once per LAST_SEEN_RESOLUTION_MS. */
export async function touchLastSeen(userId: string, deviceId: string, now = Date.now()): Promise<void> {
  const last = lastSeenWrites.get(deviceId)
  if (last !== undefined && now - last < LAST_SEEN_RESOLUTION_MS) return
  lastSeenWrites.set(deviceId, now)
  await db
    .update(devices)
    .set({ lastSeenAt: new Date(now) })
    .where(and(eq(devices.userId, userId), eq(devices.id, deviceId)))
}
