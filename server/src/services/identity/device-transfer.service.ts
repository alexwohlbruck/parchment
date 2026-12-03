import { lte } from 'drizzle-orm'
import { db } from '../../db'
import { deviceTransferSessions } from '../../schema/device-transfer.schema'
import { logger } from '../../lib/logger'

/** How far back session rows count toward a user's hourly transfer limit. */
export const TRANSFER_RATE_WINDOW_MS = 60 * 60_000
const SWEEP_INTERVAL_MS = 10 * 60_000

let sweepTimer: ReturnType<typeof setInterval> | undefined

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

export function startDeviceTransferSweep() {
  if (process.env.NODE_ENV === 'test') return
  const run = () =>
    sweepDeviceTransfers().catch((err) => logger.error({ err }, 'Device transfer sweep failed'))
  sweepTimer ??= setInterval(run, SWEEP_INTERVAL_MS)
  sweepTimer.unref?.()
}
