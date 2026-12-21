import { and, eq, lt, min, ne, or } from 'drizzle-orm'
import { db } from '../../db'
import { pushTokens, type PushTokenRow } from '../../schema/push-tokens.schema'
import { generateId } from '../../lib/id'
import { logger } from '../../lib/logger'
import { dueSweep } from '../system/due-sweep.service'
import type {
  PushCapability,
  PushEnvironment,
  PushTokenKind,
} from '../../types/devices.types'

export const PUSH_TOKEN_MAX_IDLE_MS = 60 * 24 * 60 * 60_000

export interface PushTokenInput {
  kind: PushTokenKind
  token: string
  environment?: PushEnvironment | null
  capabilities: PushCapability[]
  locale?: string | null
}

/** Store a device's token for one kind. A token seen on another device or user moves here. */
export async function savePushToken(
  userId: string,
  deviceId: string,
  input: PushTokenInput,
): Promise<void> {
  const now = new Date()
  await db.transaction(async (tx) => {
    await tx
      .delete(pushTokens)
      .where(
        and(
          eq(pushTokens.kind, input.kind),
          eq(pushTokens.token, input.token),
          or(ne(pushTokens.userId, userId), ne(pushTokens.deviceId, deviceId)),
        ),
      )
    await tx
      .insert(pushTokens)
      .values({
        id: generateId(),
        userId,
        deviceId,
        kind: input.kind,
        token: input.token,
        environment: input.environment ?? null,
        capabilities: input.capabilities,
        locale: input.locale ?? null,
      })
      .onConflictDoUpdate({
        target: [pushTokens.userId, pushTokens.deviceId, pushTokens.kind],
        set: {
          token: input.token,
          environment: input.environment ?? null,
          capabilities: input.capabilities,
          locale: input.locale ?? null,
          updatedAt: now,
        },
      })
  })
}

export async function deletePushToken(
  userId: string,
  deviceId: string,
  kind: PushTokenKind,
): Promise<void> {
  await db
    .delete(pushTokens)
    .where(
      and(
        eq(pushTokens.userId, userId),
        eq(pushTokens.deviceId, deviceId),
        eq(pushTokens.kind, kind),
      ),
    )
}

export async function deletePushTokenById(id: string): Promise<void> {
  await db.delete(pushTokens).where(eq(pushTokens.id, id))
}

export async function pushTokensForDevice(
  userId: string,
  deviceId: string,
): Promise<PushTokenRow[]> {
  return db
    .select()
    .from(pushTokens)
    .where(and(eq(pushTokens.userId, userId), eq(pushTokens.deviceId, deviceId)))
}

export async function pushTokensForUser(userId: string): Promise<PushTokenRow[]> {
  return db.select().from(pushTokens).where(eq(pushTokens.userId, userId))
}

/** Delete tokens no launch has refreshed in 60 days. */
export async function sweepStalePushTokens(now = new Date()): Promise<number> {
  const removed = await db
    .delete(pushTokens)
    .where(lt(pushTokens.updatedAt, new Date(now.getTime() - PUSH_TOKEN_MAX_IDLE_MS)))
    .returning({ id: pushTokens.id })
  return removed.length
}

async function nextStaleToken(): Promise<Date | null> {
  const [row] = await db.select({ oldest: min(pushTokens.updatedAt) }).from(pushTokens)
  return row?.oldest ? new Date(row.oldest.getTime() + PUSH_TOKEN_MAX_IDLE_MS) : null
}

const pushTokenSweep = dueSweep({
  name: 'Push token sweep',
  run: async (now) => {
    const count = await sweepStalePushTokens(now)
    if (count > 0) logger.info({ count }, 'Swept stale push tokens')
    return nextStaleToken()
  },
})

export function startPushTokenSweep(): void {
  if (process.env.NODE_ENV === 'test') return
  pushTokenSweep.start()
}
