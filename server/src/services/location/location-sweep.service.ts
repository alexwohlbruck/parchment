import { lte, lt } from 'drizzle-orm'
import { db } from '../../db'
import {
  locationSharingConfig,
  encryptedLocations,
} from '../../schema/location.schema'
import { logger } from '../../lib/logger'
import {
  clearStoredLocation,
  publishLocationCleared,
} from './location-e2ee.service'

/** How long a shared location is kept after its sharer last sent one. */
export const LOCATION_RETENTION_MS = 24 * 60 * 60 * 1000

const RETENTION_SWEEP_INTERVAL_MS = 60 * 60 * 1000

/** Delete shared locations older than the retention window and tell recipients. */
export async function sweepStaleLocations(now = new Date()): Promise<number> {
  const cutoff = new Date(now.getTime() - LOCATION_RETENTION_MS)
  const removed = await db
    .delete(encryptedLocations)
    .where(lt(encryptedLocations.updatedAt, cutoff))
    .returning({
      userId: encryptedLocations.userId,
      forFriendHandle: encryptedLocations.forFriendHandle,
    })

  for (const row of removed) {
    await publishLocationCleared(row.userId, row.forFriendHandle).catch((err) =>
      logger.error({ err, userId: row.userId }, 'Failed to publish location:cleared'),
    )
  }
  return removed.length
}

const EXPIRY_SWEEP_INTERVAL_MS = 60 * 1000

/**
 * End shares whose time is up: drop the config and the held location, and
 * tell each viewer to remove the marker. Reads already hide expired shares;
 * this makes the viewer's map catch up without a refetch.
 */
export async function sweepExpiredShares(now = new Date()): Promise<number> {
  const expired = await db
    .delete(locationSharingConfig)
    .where(lte(locationSharingConfig.expiresAt, now))
    .returning({
      userId: locationSharingConfig.userId,
      friendHandle: locationSharingConfig.friendHandle,
    })

  for (const row of expired) {
    await clearStoredLocation(row.userId, row.friendHandle)
  }
  return expired.length
}

let retentionTimer: ReturnType<typeof setInterval> | null = null

let expiryTimer: ReturnType<typeof setInterval> | null = null

function every(
  intervalMs: number,
  sweep: () => Promise<number>,
  label: string,
): ReturnType<typeof setInterval> {
  const run = () =>
    sweep()
      .then((count) => {
        if (count > 0) logger.info({ count }, label)
      })
      .catch((err) => logger.error({ err }, `${label}: failed`))
  void run()
  const timer = setInterval(run, intervalMs)
  timer.unref?.()
  return timer
}

export function startLocationRetentionSweep(): void {
  if (process.env.NODE_ENV === 'test') return
  retentionTimer ??= every(
    RETENTION_SWEEP_INTERVAL_MS,
    () => sweepStaleLocations(),
    'Swept stale shared locations',
  )
  expiryTimer ??= every(
    EXPIRY_SWEEP_INTERVAL_MS,
    () => sweepExpiredShares(),
    'Ended expired location shares',
  )
}

// ============================================================================
// Encrypted Location Cache (for live sharing)
// ============================================================================
