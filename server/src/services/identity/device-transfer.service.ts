import { and, eq, gt, isNotNull, isNull, lte, min, sql } from 'drizzle-orm'
import { db } from '../../db'
import { deviceTransferSessions } from '../../schema/device-transfer.schema'
import { generateId } from '../../lib/id'
import { dueSweep, earliest } from '../system/due-sweep.service'

/** How far back session rows count toward a user's hourly transfer limit. */
export const TRANSFER_RATE_WINDOW_MS = 60 * 60_000
const SESSION_TTL_MS = 60_000

export type TransferSessionProblem =
  | 'not-found'
  | 'not-yours'
  | 'consumed'
  | 'expired'
  | 'already-uploaded'
  | 'not-uploaded'

type TransferSession = typeof deviceTransferSessions.$inferSelect

export interface SealedTransfer {
  sessionId: string
  receiverEphemeralPub: string
  senderEphemeralPub: TransferSession['senderEphemeralPub']
  sealedSeed: TransferSession['sealedSeed']
  senderSignature: TransferSession['senderSignature']
}

export async function recentTransferSessionCount(userId: string): Promise<number> {
  const windowStart = new Date(Date.now() - TRANSFER_RATE_WINDOW_MS)
  const rows = await db
    .select({ count: sql<number>`count(*)::int` })
    .from(deviceTransferSessions)
    .where(
      and(
        eq(deviceTransferSessions.userId, userId),
        gt(deviceTransferSessions.createdAt, windowStart),
      ),
    )
  return Number(rows[0]?.count ?? 0)
}

export async function createTransferSession(userId: string, receiverEphemeralPub: string) {
  const id = generateId()
  const now = new Date()
  await db.insert(deviceTransferSessions).values({
    id,
    userId,
    receiverEphemeralPub,
    consumed: false,
    createdAt: now,
    expiresAt: new Date(now.getTime() + SESSION_TTL_MS),
  })
  deviceTransferSweep.dueBy(now.getTime() + SESSION_TTL_MS)
  return {
    sessionId: id,
    expiresAt: new Date(now.getTime() + SESSION_TTL_MS).toISOString(),
  }
}

async function findTransferSession(id: string): Promise<TransferSession | undefined> {
  const row = await db
    .select()
    .from(deviceTransferSessions)
    .where(eq(deviceTransferSessions.id, id))
    .limit(1)
  return row[0]
}

function sessionProblem(session: TransferSession | undefined, userId: string): TransferSessionProblem | null {
  if (!session) return 'not-found'
  if (session.userId !== userId) return 'not-yours'
  if (session.consumed) return 'consumed'
  if (session.expiresAt.getTime() < Date.now()) return 'expired'
  return null
}

// One conditional UPDATE, so two racing senders cannot both fill the payload.
export async function uploadSealedSeed(
  id: string,
  userId: string,
  payload: { senderEphemeralPub: string; sealedSeed: string; senderSignature: string },
): Promise<TransferSessionProblem | null> {
  const updated = await db
    .update(deviceTransferSessions)
    .set({
      senderEphemeralPub: payload.senderEphemeralPub,
      sealedSeed: payload.sealedSeed,
      senderSignature: payload.senderSignature,
    })
    .where(
      and(
        eq(deviceTransferSessions.id, id),
        eq(deviceTransferSessions.userId, userId),
        eq(deviceTransferSessions.consumed, false),
        gt(deviceTransferSessions.expiresAt, new Date()),
        isNull(deviceTransferSessions.sealedSeed),
      ),
    )
    .returning({ id: deviceTransferSessions.id })

  if (updated.length > 0) return null

  return sessionProblem(await findTransferSession(id), userId) ?? 'already-uploaded'
}

export async function consumeTransferSession(
  id: string,
  userId: string,
): Promise<{ problem: TransferSessionProblem } | { transfer: SealedTransfer }> {
  const session = await findTransferSession(id)
  const problem = sessionProblem(session, userId)
  if (problem || !session) return { problem: problem ?? 'not-found' }
  if (!session.sealedSeed) return { problem: 'not-uploaded' }

  const consumed = await db
    .update(deviceTransferSessions)
    .set({ consumed: true, sealedSeed: null, senderSignature: null })
    .where(
      and(
        eq(deviceTransferSessions.id, id),
        eq(deviceTransferSessions.consumed, false),
      ),
    )
    .returning()
  if (consumed.length === 0) return { problem: 'consumed' }

  return {
    transfer: {
      sessionId: session.id,
      receiverEphemeralPub: session.receiverEphemeralPub,
      senderEphemeralPub: session.senderEphemeralPub,
      sealedSeed: session.sealedSeed,
      senderSignature: session.senderSignature,
    },
  }
}

// Empties the session rather than deleting it, so it still counts toward the hourly limit.
export async function cancelTransferSession(id: string, userId: string): Promise<void> {
  await db
    .update(deviceTransferSessions)
    .set({
      consumed: true,
      sealedSeed: null,
      senderSignature: null,
      expiresAt: new Date(),
    })
    .where(
      and(
        eq(deviceTransferSessions.id, id),
        eq(deviceTransferSessions.userId, userId),
      ),
    )
}

/** Empties expired sessions at once; deletes rows only once they've left the rate window. */
export async function sweepDeviceTransfers(now = Date.now()) {
  await db
    .update(deviceTransferSessions)
    .set({ sealedSeed: null, senderSignature: null })
    .where(lte(deviceTransferSessions.expiresAt, new Date(now)))
  await db
    .delete(deviceTransferSessions)
    .where(lte(deviceTransferSessions.createdAt, new Date(now - TRANSFER_RATE_WINDOW_MS)))
}

/** When the next sealed seed expires or the oldest session leaves the rate window. */
async function nextTransferCleanup(): Promise<Date | null> {
  const [row] = await db
    .select({
      seed: sql<Date | null>`min(${deviceTransferSessions.expiresAt}) filter (where ${isNotNull(deviceTransferSessions.sealedSeed)})`.mapWith(deviceTransferSessions.expiresAt),
      oldest: min(deviceTransferSessions.createdAt),
    })
    .from(deviceTransferSessions)
  const leavesWindow = row?.oldest ? new Date(row.oldest.getTime() + TRANSFER_RATE_WINDOW_MS) : null
  return earliest(row?.seed, leavesWindow)
}

export const deviceTransferSweep = dueSweep({
  name: 'Device transfer sweep',
  run: async (now) => {
    await sweepDeviceTransfers(now.getTime())
    return nextTransferCleanup()
  },
})

export function startDeviceTransferSweep() {
  if (process.env.NODE_ENV === 'test') return
  deviceTransferSweep.start()
}
