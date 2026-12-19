import { and, eq, gt, isNull, min, sql } from 'drizzle-orm'
import { db } from '../../db'
import { webPlaceListings, type WebPlaceListing } from '../../schema/web-place-listings.schema'
import { logError, logger } from '../../lib/logger'
import { maySendNotes, noteUnmappedPlace } from './unmapped-notes.service'
import type { Place } from '../../types/place.types'
import { dueSweep } from '../system/due-sweep.service'

/** How long a found place stays open before mappers get a note about it. */
export const LISTING_TTL_MS = 24 * 60 * 60_000
const SWEEP_BATCH = 20

type Resolution = NonNullable<WebPlaceListing['resolution']>

/** Keeps a place found on the web, first finder's, so it outlives a restart and gets a note if no one adds it. */
export async function listWebPlace(place: Place, userId: string): Promise<void> {
  const expiresAt = new Date(Date.now() + LISTING_TTL_MS)
  await db.insert(webPlaceListings).values({ id: place.id, userId, place, expiresAt }).onConflictDoNothing()
  listingSweep.dueBy(expiresAt)
}

/** A listed place, while it hasn't expired. */
export async function listedWebPlace(id: string): Promise<Place | null> {
  const [row] = await db
    .select({ place: webPlaceListings.place })
    .from(webPlaceListings)
    .where(and(eq(webPlaceListings.id, id), gt(webPlaceListings.expiresAt, new Date())))
  return row?.place ?? null
}

/** Marks a listing done, so it never gets an automatic note. */
export async function resolveWebPlace(id: string, resolution: 'added' | 'noted'): Promise<void> {
  await db
    .update(webPlaceListings)
    .set({ resolvedAt: new Date(), resolution })
    .where(and(eq(webPlaceListings.id, id), isNull(webPlaceListings.resolvedAt)))
}

/** Leaves a note for every expired listing no one added or noted, claiming each first so it's posted once. */
export async function noteExpiredListings(): Promise<number> {
  if (!maySendNotes()) return 0
  const claimed = await db
    .update(webPlaceListings)
    .set({ resolvedAt: new Date() })
    .where(
      sql`${webPlaceListings.id} in (
        select ${webPlaceListings.id} from ${webPlaceListings}
        where ${webPlaceListings.resolvedAt} is null and ${webPlaceListings.expiresAt} < now()
        limit ${SWEEP_BATCH}
        for update skip locked
      )`,
    )
    .returning()
  for (const listing of claimed) {
    const { resolution, noteId } = await noteListing(listing).catch((error) => {
      logError('Failed to leave a note for a web place', error)
      return { resolution: 'failed' as const, noteId: undefined }
    })
    await db.update(webPlaceListings).set({ resolution, noteId }).where(eq(webPlaceListings.id, listing.id))
  }
  return claimed.length
}

async function noteListing({ place, userId }: WebPlaceListing): Promise<{ resolution: Resolution; noteId?: number }> {
  const center = place.geometry?.value?.center
  const name = place.name?.value
  const text = place.unmapped?.noteText
  if (!center || !name || !text) return { resolution: 'failed' }
  const { outcome, noteId } = await noteUnmappedPlace({ name, center, text, userId })
  return { resolution: outcome === 'noted' ? 'auto-noted' : outcome, noteId }
}

async function nextListingExpiry(): Promise<Date | null> {
  const [row] = await db
    .select({ next: min(webPlaceListings.expiresAt) })
    .from(webPlaceListings)
    .where(isNull(webPlaceListings.resolvedAt))
  return row?.next ?? null
}

export const listingSweep = dueSweep({
  name: 'Web place sweep',
  run: async () => {
    const count = await noteExpiredListings()
    if (count > 0) logger.info({ count }, 'Left notes for expired web places')
    return count === SWEEP_BATCH ? new Date() : nextListingExpiry()
  },
})

export function startListingSweeper(): void {
  if (process.env.NODE_ENV === 'test') return
  listingSweep.start()
}
