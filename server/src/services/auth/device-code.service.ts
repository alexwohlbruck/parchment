import { and, eq, gt, inArray, isNotNull, lte, min } from 'drizzle-orm'
import { db } from '../../db'
import { clientOrigin } from '../../config/origins.config'
import { deviceCodes, type DeviceCode } from '../../schema/device-codes.schema'
import { sessions } from '../../schema/sessions.schema'
import { generateSecret, hashSecret } from '../../lib/auth/secret-hash'
import {
  DEVICE_CODE_POLL_SECONDS,
  DEVICE_CODE_TTL_SECONDS,
  generateUserCode,
  normalizeUserCode,
  pollOutcome,
  type DeviceCodePoll,
} from '../../lib/auth/device-code'
import type { CompanionDevice } from '../../lib/auth/companion-device'
import type { DeviceCodeRequest } from '../../types/auth.types'
import { isUniqueViolation } from '../../lib/db/unique-violation'
import { publicSessionId } from '../../lib/auth/public-session-id'
import { createCompanionSession, type CompanionSessionGrant } from './companion-session.service'
import { endSessions } from './user-sessions.service'
import { dueSweep } from '../system/due-sweep.service'

const DEVICE_CODE_PREFIX = 'pdc_'
const INSERT_ATTEMPTS = 5

export interface DeviceCodeIssue {
  deviceCode: string
  userCode: string
  verificationUri: string
  interval: number
  expiresIn: number
}

export async function requestDeviceCode(
  device: CompanionDevice & { deviceId: string },
  now = new Date(),
): Promise<DeviceCodeIssue> {
  const deviceCode = generateSecret(DEVICE_CODE_PREFIX)
  const expiresAt = new Date(now.getTime() + DEVICE_CODE_TTL_SECONDS * 1000)

  for (let attempt = 1; ; attempt++) {
    const userCode = generateUserCode()
    try {
      await db.insert(deviceCodes).values({
        deviceCodeHash: hashSecret(deviceCode),
        userCode,
        ...device,
        createdAt: now,
        expiresAt,
      })
      deviceCodeSweep.dueBy(expiresAt)
      return {
        deviceCode,
        userCode,
        verificationUri: `${clientOrigin}/link`,
        interval: DEVICE_CODE_POLL_SECONDS,
        expiresIn: DEVICE_CODE_TTL_SECONDS,
      }
    } catch (err) {
      if (!isUniqueViolation(err) || attempt === INSERT_ATTEMPTS) throw err
    }
  }
}

export type DeviceTokenPoll =
  | { outcome: Exclude<DeviceCodePoll, 'approved'> }
  | { outcome: 'approved'; grant: CompanionSessionGrant }

/** One poll from the watch. An approved code hands over its session once, then is gone. */
export async function pollDeviceCode(deviceCode: string, now = new Date()): Promise<DeviceTokenPoll> {
  const hash = hashSecret(deviceCode)
  const [row] = await db.select().from(deviceCodes).where(eq(deviceCodes.deviceCodeHash, hash))
  if (!row) return { outcome: 'expired' }

  const outcome = pollOutcome(row, now)
  if (outcome === 'authorization_pending' || outcome === 'slow_down') {
    await db.update(deviceCodes).set({ lastPolledAt: now }).where(eq(deviceCodes.deviceCodeHash, hash))
    return { outcome }
  }
  if (outcome !== 'approved') return { outcome }

  const [claimed] = await db
    .delete(deviceCodes)
    .where(and(eq(deviceCodes.deviceCodeHash, hash), isNotNull(deviceCodes.approvedSessionId)))
    .returning({ sessionId: deviceCodes.approvedSessionId })
  if (!claimed?.sessionId) return { outcome: 'expired' }

  const [session] = await db
    .select({ id: sessions.id, expiresAt: sessions.expiresAt })
    .from(sessions)
    .where(eq(sessions.id, claimed.sessionId))
  if (!session) return { outcome: 'expired' }
  return {
    outcome: 'approved',
    grant: { token: session.id, expiresAt: session.expiresAt, sessionId: publicSessionId(session.id) },
  }
}

async function pendingCode(userCode: string, now: Date): Promise<DeviceCode | null> {
  const code = normalizeUserCode(userCode)
  if (!code) return null
  const [row] = await db
    .select()
    .from(deviceCodes)
    .where(
      and(eq(deviceCodes.userCode, code), eq(deviceCodes.status, 'pending'), gt(deviceCodes.expiresAt, now)),
    )
  return row ?? null
}

/** What is asking to sign in with this code, for the approval page; null for a wrong or spent code. */
export async function describeDeviceCode(userCode: string, now = new Date()): Promise<DeviceCodeRequest | null> {
  const row = await pendingCode(userCode, now)
  return row && { platform: row.platform, model: row.model, createdAt: row.createdAt }
}

export type DeviceCodeDecision = 'done' | 'not-found' | 'not-allowed'

/** Signs the watch in as a child of the approver's session. */
export async function approveDeviceCode(
  userId: string,
  approverSessionId: string,
  userCode: string,
  now = new Date(),
): Promise<DeviceCodeDecision> {
  const row = await pendingCode(userCode, now)
  if (!row) return 'not-found'

  const grant = await createCompanionSession(userId, approverSessionId, {
    platform: row.platform,
    model: row.model,
    deviceId: row.deviceId,
  })
  if (!grant) return 'not-allowed'

  const approved = await db
    .update(deviceCodes)
    .set({ status: 'approved', approvedSessionId: grant.token })
    .where(and(eq(deviceCodes.deviceCodeHash, row.deviceCodeHash), eq(deviceCodes.status, 'pending')))
    .returning({ hash: deviceCodes.deviceCodeHash })
  if (approved.length === 0) {
    await endSessions([grant.token])
    return 'not-found'
  }
  return 'done'
}

export async function denyDeviceCode(userCode: string, now = new Date()): Promise<DeviceCodeDecision> {
  const row = await pendingCode(userCode, now)
  if (!row) return 'not-found'
  await db
    .update(deviceCodes)
    .set({ status: 'denied' })
    .where(and(eq(deviceCodes.deviceCodeHash, row.deviceCodeHash), eq(deviceCodes.status, 'pending')))
  return 'done'
}

/** Drops expired codes, and the sessions of any approved code its watch never collected. */
export async function sweepDeviceCodes(now = new Date()): Promise<void> {
  const expired = and(lte(deviceCodes.expiresAt, now), isNotNull(deviceCodes.approvedSessionId))
  const unclaimed = await db.select({ sessionId: deviceCodes.approvedSessionId }).from(deviceCodes).where(expired)
  const sessionIds = unclaimed.flatMap((row) => (row.sessionId ? [row.sessionId] : []))
  if (sessionIds.length > 0) await db.delete(sessions).where(inArray(sessions.id, sessionIds))
  await db.delete(deviceCodes).where(lte(deviceCodes.expiresAt, now))
}

async function nextDeviceCodeExpiry(): Promise<Date | null> {
  const [row] = await db.select({ next: min(deviceCodes.expiresAt) }).from(deviceCodes)
  return row?.next ?? null
}

export const deviceCodeSweep = dueSweep({
  name: 'Device code sweep',
  run: async (now) => {
    await sweepDeviceCodes(now)
    return nextDeviceCodeExpiry()
  },
})

export function startDeviceCodeSweep() {
  if (process.env.NODE_ENV === 'test') return
  deviceCodeSweep.start()
}
