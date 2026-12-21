import { isNotNull, lte, lt, min } from 'drizzle-orm'
import { db } from '../../db'
import {
  locationSharingConfig,
  encryptedLocations,
} from '../../schema/location.schema'
import { logger } from '../../lib/logger'
import { dueSweep } from '../system/due-sweep.service'
import {
  clearStoredLocation,
  publishLocationCleared,
} from './location-e2ee.service'

/** How long a shared location is kept after its sharer last sent one. */
export const LOCATION_RETENTION_MS = 24 * 60 * 60 * 1000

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

/** When the oldest held location leaves the retention window. */
async function nextStaleLocation(): Promise<Date | null> {
  const [row] = await db.select({ oldest: min(encryptedLocations.updatedAt) }).from(encryptedLocations)
  return row?.oldest ? new Date(row.oldest.getTime() + LOCATION_RETENTION_MS) : null
}

/** When the next timed share ends. */
async function nextShareExpiry(): Promise<Date | null> {
  const [row] = await db
    .select({ next: min(locationSharingConfig.expiresAt) })
    .from(locationSharingConfig)
    .where(isNotNull(locationSharingConfig.expiresAt))
  return row?.next ?? null
}

export const staleLocationSweep = dueSweep({
  name: 'Stale shared location sweep',
  run: async (now) => {
    await sweepStaleLocations(now)
    return nextStaleLocation()
  },
})

export const shareExpirySweep = dueSweep({
  name: 'Location share expiry sweep',
  run: async (now) => {
    await sweepExpiredShares(now)
    return nextShareExpiry()
  },
})

export function startLocationRetentionSweep(): void {
  if (process.env.NODE_ENV === 'test') return
  staleLocationSweep.start()
  shareExpirySweep.start()
}
