import { and, eq, gt, inArray, isNull, or } from 'drizzle-orm'
import { db } from '../../db'
import {
  encryptedLocations,
  locationSharingConfig,
  locationSharingSettings,
} from '../../schema/location.schema'
import { logger } from '../../lib/logger'
import { emit } from '../realtime/emit'
import { getUserHandle } from '../user/user.service'
import { getLocationSharingConfigs, publishLocationCleared } from './location-e2ee.service'

export async function getNotifyOnLook(userId: string): Promise<boolean> {
  const [row] = await db
    .select({ notifyOnLook: locationSharingSettings.notifyOnLook })
    .from(locationSharingSettings)
    .where(eq(locationSharingSettings.userId, userId))
    .limit(1)
  return row?.notifyOnLook ?? false
}

/**
 * Turn "Let me know when friends check my location" on or off. Turning it on
 * deletes every location held for friends, so the server has nothing to show.
 * Returns whether the value changed.
 */
export async function setNotifyOnLook(userId: string, notifyOnLook: boolean): Promise<boolean> {
  const previous = await getNotifyOnLook(userId)
  await db
    .insert(locationSharingSettings)
    .values({ userId, notifyOnLook })
    .onConflictDoUpdate({
      target: locationSharingSettings.userId,
      set: { notifyOnLook, updatedAt: new Date() },
    })
  if (previous === notifyOnLook) return false

  if (notifyOnLook) {
    const cleared = await db
      .delete(encryptedLocations)
      .where(eq(encryptedLocations.userId, userId))
      .returning({ forFriendHandle: encryptedLocations.forFriendHandle })
    for (const row of cleared) {
      void publishLocationCleared(userId, row.forFriendHandle).catch((err) =>
        logger.error({ err }, 'Failed to publish location:cleared'),
      )
    }
  }

  emit.user('location-settings:changed', { notifyOnLook }, userId)
  const senderHandle = await getUserHandle(userId)
  if (senderHandle) {
    for (const config of await getLocationSharingConfigs(userId)) {
      if (!config.enabled) continue
      void emit
        .encryptedLocation(
          'location-settings:changed',
          { senderHandle, locationOnRequest: notifyOnLook },
          config.friendHandle,
        )
        .catch((err) => logger.error({ err }, 'Failed to publish location-settings:changed'))
    }
  }
  return true
}

/**
 * Of `sharerUserIds`, those who share with `viewerHandle` and have asked to
 * be told about looks: the viewer sees them only on request.
 */
export async function onRequestSharers(
  viewerHandle: string,
  sharerUserIds: string[],
  now = new Date(),
): Promise<Set<string>> {
  if (sharerUserIds.length === 0) return new Set()
  const rows = await db
    .select({ userId: locationSharingConfig.userId })
    .from(locationSharingConfig)
    .innerJoin(
      locationSharingSettings,
      and(
        eq(locationSharingSettings.userId, locationSharingConfig.userId),
        eq(locationSharingSettings.notifyOnLook, true),
      ),
    )
    .where(
      and(
        inArray(locationSharingConfig.userId, sharerUserIds),
        eq(locationSharingConfig.friendHandle, viewerHandle),
        eq(locationSharingConfig.enabled, true),
        or(isNull(locationSharingConfig.expiresAt), gt(locationSharingConfig.expiresAt, now)),
      ),
    )
  return new Set(rows.map((r) => r.userId))
}

/** On-request sharers holding a location for any friend, with each row's age. */
export async function heldOnRequestLocations() {
  return db
    .select({
      userId: encryptedLocations.userId,
      forFriendHandle: encryptedLocations.forFriendHandle,
      updatedAt: encryptedLocations.updatedAt,
    })
    .from(encryptedLocations)
    .innerJoin(
      locationSharingSettings,
      and(
        eq(locationSharingSettings.userId, encryptedLocations.userId),
        eq(locationSharingSettings.notifyOnLook, true),
      ),
    )
}
