/**
 * Location E2EE Service
 *
 * Handles encrypted location sharing with friends via federation handles.
 * All location data is end-to-end encrypted - the server only stores ciphertext.
 */

import type { FederationResult } from '../../types/federation.types'
import { and, eq, gt, isNull, lte, lt, or } from 'drizzle-orm'
import { db } from '../../db'
import {
  locationSharingConfig,
  encryptedLocations,
  LocationSharingConfig,
  NewLocationSharingConfig,
  EncryptedLocation,
  NewEncryptedLocation,
} from '../../schema/location.schema'
import { friendships } from '../../schema/friendships.schema'
import { generateId } from '../../lib/id'
import { buildHandle } from '../federation/federation.service'
import { emit } from '../realtime/emit'
import { users } from '../../schema/users.schema'
import { logger } from '../../lib/logger'
import { isShareActive } from '../../lib/location/location-share'

// ============================================================================
// Location Sharing Configuration
// ============================================================================

const unexpired = (now: Date) =>
  or(
    isNull(locationSharingConfig.expiresAt),
    gt(locationSharingConfig.expiresAt, now),
  )

/** The user's sharing configs, leaving out shares that have expired. */
export async function getLocationSharingConfigs(
  userId: string,
  now = new Date(),
): Promise<LocationSharingConfig[]> {
  return await db
    .select()
    .from(locationSharingConfig)
    .where(and(eq(locationSharingConfig.userId, userId), unexpired(now)))
}

/**
 * Get location sharing config for a specific friend
 */
export async function getLocationSharingConfigForFriend(
  userId: string,
  friendHandle: string,
): Promise<LocationSharingConfig | null> {
  const [config] = await db
    .select()
    .from(locationSharingConfig)
    .where(
      and(
        eq(locationSharingConfig.userId, userId),
        eq(locationSharingConfig.friendHandle, friendHandle),
      ),
    )
    .limit(1)

  return config || null
}

/** Enable or update location sharing with a friend; no expiry shares until turned off. */
export async function setLocationSharingConfig(
  userId: string,
  friendHandle: string,
  config: { enabled?: boolean; expiresAt?: Date | null },
): Promise<LocationSharingConfig> {
  const existing = await getLocationSharingConfigForFriend(userId, friendHandle)

  if (config.enabled === false) {
    await clearStoredLocation(userId, friendHandle)
  }

  if (existing) {
    const [updated] = await db
      .update(locationSharingConfig)
      .set({
        enabled: config.enabled ?? existing.enabled,
        expiresAt: config.expiresAt ?? null,
        updatedAt: new Date(),
      })
      .where(eq(locationSharingConfig.id, existing.id))
      .returning()

    return updated
  }

  const newConfig: NewLocationSharingConfig = {
    id: generateId(),
    userId,
    friendHandle,
    enabled: config.enabled ?? true,
    expiresAt: config.expiresAt ?? null,
  }

  const [created] = await db
    .insert(locationSharingConfig)
    .values(newConfig)
    .returning()

  return created
}

/**
 * Disable location sharing with a friend.
 *
 * Deletes the sharing config AND the cached ciphertext row, then emits a
 * `location:cleared` event to the recipient so their UI evicts the marker
 * immediately (otherwise the last-known position lingers until the next
 * refetch). Failure to emit must not break the disable; the recipient
 * will still drop the entry on their next `realtime:reconnected` refetch.
 */
export async function disableLocationSharing(
  userId: string,
  friendHandle: string,
): Promise<boolean> {
  const result = await db
    .delete(locationSharingConfig)
    .where(
      and(
        eq(locationSharingConfig.userId, userId),
        eq(locationSharingConfig.friendHandle, friendHandle),
      ),
    )
    .returning()

  await clearStoredLocation(userId, friendHandle)

  return result.length > 0
}

/**
 * Drop the ciphertext held for one friend and tell them to remove the
 * marker. The emit is best-effort: the row is gone either way, and the
 * friend's next reconnect refetch converges.
 */
async function clearStoredLocation(
  userId: string,
  friendHandle: string,
): Promise<void> {
  await db
    .delete(encryptedLocations)
    .where(
      and(
        eq(encryptedLocations.userId, userId),
        eq(encryptedLocations.forFriendHandle, friendHandle),
      ),
    )

  void publishLocationCleared(userId, friendHandle).catch((err) => {
    logger.error(
      { err, userId, friendHandle },
      'Failed to publish location:cleared realtime event',
    )
  })
}

async function publishLocationCleared(
  senderUserId: string,
  recipientHandle: string,
): Promise<void> {
  const [sender] = await db
    .select({ alias: users.alias })
    .from(users)
    .where(eq(users.id, senderUserId))
    .limit(1)
  if (!sender?.alias) return

  await emit.encryptedLocation(
    'location:cleared',
    { senderHandle: buildHandle(sender.alias) },
    recipientHandle,
  )
}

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

/**
 * Result of an attempted store. `replayed` means the incoming nonce was
 * not strictly newer than the existing row's — we drop the write and
 * keep the existing row to defeat replay attacks (federation messages
 * can be re-sent by an attacker who captured them).
 */
export type StoreEncryptedLocationResult =
  | { stored: true; row: EncryptedLocation }
  | { stored: false; replayed: true; row: EncryptedLocation }

/**
 * Store encrypted location for a friend. Called when a user broadcasts.
 *
 * Authorization is the caller's responsibility — both the local POST
 * controller and the federation receive handler must verify friendship
 * before invoking this.
 *
 * Replay protection: the v2 `nonce` carries the sender's RFC 3339
 * timestamp. We refuse to overwrite a stored row with an equal-or-older
 * nonce. Without this guard a captured ciphertext could be replayed to
 * roll the recipient's view back in time.
 */
export async function storeEncryptedLocation(
  userId: string,
  forFriendHandle: string,
  encryptedLocation: string,
  nonce: string,
): Promise<StoreEncryptedLocationResult> {
  const existing = await db
    .select()
    .from(encryptedLocations)
    .where(
      and(
        eq(encryptedLocations.userId, userId),
        eq(encryptedLocations.forFriendHandle, forFriendHandle),
      ),
    )
    .limit(1)

  let row: EncryptedLocation
  if (existing.length > 0) {
    if (!isNonceNewer(nonce, existing[0].nonce)) {
      return { stored: false, replayed: true, row: existing[0] }
    }
    const [updated] = await db
      .update(encryptedLocations)
      .set({ encryptedLocation, nonce, updatedAt: new Date() })
      .where(eq(encryptedLocations.id, existing[0].id))
      .returning()
    row = updated
  } else {
    const newLocation: NewEncryptedLocation = {
      id: generateId(),
      userId,
      forFriendHandle,
      encryptedLocation,
      nonce,
    }
    const [created] = await db
      .insert(encryptedLocations)
      .values(newLocation)
      .returning()
    row = created
  }

  // Push to recipient via realtime (fire-and-forget; failure must not
  // break the broadcast). Sender handle is built from their alias so the
  // client can match the row to the friend record.
  void publishLocationUpdate(row).catch((err) => {
    logger.error(
      { err, eventLocationId: row.id },
      'Failed to publish location:updated realtime event',
    )
  })

  return { stored: true, row }
}

/**
 * Compare two RFC 3339 timestamps. Returns true iff `incoming` is
 * strictly newer than `existing`. Falls back to string compare if either
 * fails to parse — RFC 3339 sorts lexicographically, so this is sound for
 * well-formed timestamps and conservative (refuses) for malformed ones.
 */
function isNonceNewer(incoming: string, existing: string): boolean {
  const a = Date.parse(incoming)
  const b = Date.parse(existing)
  if (Number.isFinite(a) && Number.isFinite(b)) return a > b
  return incoming > existing
}

async function publishLocationUpdate(row: EncryptedLocation): Promise<void> {
  const [sender] = await db
    .select({ alias: users.alias })
    .from(users)
    .where(eq(users.id, row.userId))
    .limit(1)
  if (!sender?.alias) return

  await emit.encryptedLocation(
    'location:updated',
    {
      id: row.id,
      fromUserId: row.userId,
      senderHandle: buildHandle(sender.alias),
      encryptedLocation: row.encryptedLocation,
      nonce: row.nonce,
      updatedAt: row.updatedAt.toISOString(),
    },
    row.forFriendHandle,
  )
}

/**
 * Get encrypted location that a user has stored for a specific friend
 * (Used when friend requests location)
 */
export async function getEncryptedLocationForFriend(
  userId: string,
  forFriendHandle: string,
): Promise<EncryptedLocation | null> {
  const [location] = await db
    .select()
    .from(encryptedLocations)
    .where(
      and(
        eq(encryptedLocations.userId, userId),
        eq(encryptedLocations.forFriendHandle, forFriendHandle),
      ),
    )
    .limit(1)

  return location || null
}

/**
 * Result type for friend locations with sender info
 */
export interface FriendEncryptedLocation extends EncryptedLocation {
  senderHandle: string | null
}

/**
 * Get all encrypted locations sent TO this user — but only by users who
 * are still accepted friends. Filtering by friendship at read time is
 * defense-in-depth: even if a stale or maliciously-planted ciphertext
 * row existed for a non-friend handle, this won't surface it to the
 * client.
 */
export async function getEncryptedLocationsFromFriends(
  userId: string,
  now = new Date(),
): Promise<FriendEncryptedLocation[]> {
  const [user] = await db
    .select({ alias: users.alias })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1)

  if (!user?.alias) return []

  const userHandle = buildHandle(user.alias)

  const [friendHandles, results] = await Promise.all([
    // This user's accepted friendships — handles only.
    db
      .select({ handle: friendships.friendHandle })
      .from(friendships)
      .where(
        and(
          eq(friendships.userId, userId),
          eq(friendships.status, 'accepted'),
        ),
      ),
    // Encrypted-location rows targeted at this user, joined with the
    // sender so we can build their handle.
    db
      .select({
        id: encryptedLocations.id,
        userId: encryptedLocations.userId,
        forFriendHandle: encryptedLocations.forFriendHandle,
        encryptedLocation: encryptedLocations.encryptedLocation,
        nonce: encryptedLocations.nonce,
        updatedAt: encryptedLocations.updatedAt,
        senderAlias: users.alias,
      })
      .from(encryptedLocations)
      .leftJoin(users, eq(users.id, encryptedLocations.userId))
      .innerJoin(
        locationSharingConfig,
        and(
          eq(locationSharingConfig.userId, encryptedLocations.userId),
          eq(locationSharingConfig.friendHandle, encryptedLocations.forFriendHandle),
          eq(locationSharingConfig.enabled, true),
          unexpired(now),
        ),
      )
      .where(eq(encryptedLocations.forFriendHandle, userHandle)),
  ])

  const friendSet = new Set(friendHandles.map((f) => f.handle))

  return results
    .filter((r) =>
      r.senderAlias
        ? friendSet.has(buildHandle(r.senderAlias))
        : false,
    )
    .map((r) => ({
      id: r.id,
      userId: r.userId,
      forFriendHandle: r.forFriendHandle,
      encryptedLocation: r.encryptedLocation,
      nonce: r.nonce,
      updatedAt: r.updatedAt,
      senderHandle: r.senderAlias ? buildHandle(r.senderAlias) : null,
    }))
}

// ============================================================================
// Federation Handlers - Called by federation.service when receiving messages
// ============================================================================

/**
 * Handle incoming location request from a remote friend
 */
export async function handleIncomingLocationRequest(
  senderHandle: string,
  recipientAlias: string,
): Promise<FederationResult> {
  const { getLocalUserIdByAlias } = await import('../user/user.service')

  const localUserId = await getLocalUserIdByAlias(recipientAlias)
  if (!localUserId) {
    return { success: false, error: 'User not found' }
  }

  const config = await getLocationSharingConfigForFriend(
    localUserId,
    senderHandle,
  )
  if (!config || !isShareActive(config)) {
    return { success: false, error: 'Location sharing not enabled' }
  }

  // Note: The actual location response happens via client polling, not server push
  return { success: true }
}
