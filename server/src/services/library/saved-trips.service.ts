import { and, desc, eq } from 'drizzle-orm'
import { archivedAtValue } from './archive-sql'
import { db } from '../../db'
import { savedTrips, type SavedTrip } from '../../schema/saved-trips.schema'
import { generateId } from '../../lib/id'

export interface SavedTripContent {
  metadataEncrypted?: string
  metadataKeyVersion?: number
  bodyEncrypted?: string
}

export async function getSavedTrips(userId: string): Promise<SavedTrip[]> {
  return await db
    .select()
    .from(savedTrips)
    .where(eq(savedTrips.userId, userId))
    .orderBy(desc(savedTrips.createdAt))
}

export async function getSavedTripById(
  id: string,
  userId: string,
): Promise<SavedTrip | undefined> {
  const [row] = await db
    .select()
    .from(savedTrips)
    .where(and(eq(savedTrips.id, id), eq(savedTrips.userId, userId)))
    .limit(1)
  return row
}

/** Mints the row only: its id is what the client derives the trip's keys from. */
export async function createSavedTrip(userId: string): Promise<SavedTrip> {
  const [inserted] = await db
    .insert(savedTrips)
    .values({ id: generateId(), userId })
    .returning()
  return inserted
}

export async function updateSavedTrip(
  id: string,
  userId: string,
  content: SavedTripContent,
): Promise<SavedTrip | undefined> {
  const set: Partial<SavedTrip> = { updatedAt: new Date() }
  if (content.metadataEncrypted !== undefined) set.metadataEncrypted = content.metadataEncrypted
  if (content.metadataKeyVersion !== undefined) set.metadataKeyVersion = content.metadataKeyVersion
  if (content.bodyEncrypted !== undefined) set.bodyEncrypted = content.bodyEncrypted
  const [updated] = await db
    .update(savedTrips)
    .set(set)
    .where(and(eq(savedTrips.id, id), eq(savedTrips.userId, userId)))
    .returning()
  return updated
}

export async function deleteSavedTrip(id: string, userId: string): Promise<boolean> {
  const deleted = await db
    .delete(savedTrips)
    .where(and(eq(savedTrips.id, id), eq(savedTrips.userId, userId)))
    .returning({ id: savedTrips.id })
  return deleted.length > 0
}

/** Leaves `updatedAt` alone: filing a trip away isn't an edit to it. */
export async function setSavedTripArchived(
  id: string,
  userId: string,
  archived: boolean,
): Promise<SavedTrip | undefined> {
  const [updated] = await db
    .update(savedTrips)
    .set({ archivedAt: archivedAtValue(savedTrips.archivedAt, archived) })
    .where(and(eq(savedTrips.id, id), eq(savedTrips.userId, userId)))
    .returning()
  return updated
}
