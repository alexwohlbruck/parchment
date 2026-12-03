import { and, eq } from 'drizzle-orm'
import { db } from '../../db'
import { wrappedMasterKeys } from '../../schema/wrapped-master-keys.schema'

export const DEFAULT_WRAP_ALGO = 'aes-256-gcm-prf-v1'

export interface WrappedKeySlotInput {
  credentialId: string
  wrappedKm: string
  slotSignature: string
  wrapAlgo?: string
}

function slotOf(userId: string, credentialId: string) {
  return and(
    eq(wrappedMasterKeys.userId, userId),
    eq(wrappedMasterKeys.credentialId, credentialId),
  )
}

export function listWrappedKeySlots(userId: string) {
  return db
    .select()
    .from(wrappedMasterKeys)
    .where(eq(wrappedMasterKeys.userId, userId))
}

export async function upsertWrappedKeySlot(userId: string, slot: WrappedKeySlotInput): Promise<void> {
  await db
    .insert(wrappedMasterKeys)
    .values({
      userId,
      credentialId: slot.credentialId,
      wrappedKm: slot.wrappedKm,
      wrapAlgo: slot.wrapAlgo ?? DEFAULT_WRAP_ALGO,
      slotSignature: slot.slotSignature,
      createdAt: new Date(),
    })
    .onConflictDoUpdate({
      target: [wrappedMasterKeys.userId, wrappedMasterKeys.credentialId],
      set: {
        wrappedKm: slot.wrappedKm,
        wrapAlgo: slot.wrapAlgo ?? DEFAULT_WRAP_ALGO,
        slotSignature: slot.slotSignature,
      },
    })
}

export async function deleteWrappedKeySlot(userId: string, credentialId: string): Promise<void> {
  await db.delete(wrappedMasterKeys).where(slotOf(userId, credentialId))
}

export async function markWrappedKeySlotUsed(userId: string, credentialId: string): Promise<void> {
  await db
    .update(wrappedMasterKeys)
    .set({ lastUsedAt: new Date() })
    .where(slotOf(userId, credentialId))
}
