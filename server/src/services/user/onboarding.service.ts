import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { emit } from '../realtime/emit'

/** Stamps onboarding as done and tells the user's clients. Returns the ISO time. */
export async function completeOnboarding(userId: string): Promise<string> {
  const now = new Date()
  await db
    .update(users)
    .set({ onboardingCompletedAt: now })
    .where(eq(users.id, userId))

  await emit.userProfile(
    'user:profile-updated',
    { id: userId, onboardingCompletedAt: now.toISOString() },
    userId,
  )

  return now.toISOString()
}
